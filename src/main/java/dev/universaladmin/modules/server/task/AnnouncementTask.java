package dev.universaladmin.modules.server.task;

import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.server.ServerPermissions;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.CoreTaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import dev.universaladmin.status.PlayerStatus;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;
import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * A message to everyone on this server, one of several each time if there
 * are more. Sent directly instead of through the broadcast action: an audit
 * entry for every tip would bury the others.
 */
public final class AnnouncementTask extends CoreTaskKind {

    static final String CHANNEL = "channel";
    /** MiniMessage, one text per line. */
    static final String TEXTS = "texts";
    static final String ORDER = "order";
    static final String MIN_PLAYERS = "min_players";
    static final String SOUND = "sound";

    private static final String TITLE = "title";
    private static final String ACTIONBAR = "actionbar";
    private static final String RANDOM = "random";

    private static final int MAX_LENGTH = 8000;
    static final int MAX_TEXTS = 50;
    static final int MAX_TEXT_LENGTH = 1000;
    private static final List<String> SOUNDS = List.of("block.note_block.bell", "block.note_block.pling",
            "entity.experience_orb.pickup", "entity.player.levelup", "ui.toast.challenge_complete");
    private static final Duration TITLE_FADE_IN = Duration.ofMillis(500);
    private static final Duration TITLE_STAY = Duration.ofSeconds(5);
    private static final Duration TITLE_FADE_OUT = Duration.ofSeconds(1);

    private final NotificationService notifications;
    private final ServiceRegistry services;
    private final RandomGenerator random;

    public AnnouncementTask(MessageService messages, NotificationService notifications, ServiceRegistry services) {
        this(messages, notifications, services, RandomGenerator.getDefault());
    }

    AnnouncementTask(MessageService messages, NotificationService notifications, ServiceRegistry services, RandomGenerator random) {
        super("announcement", Material.WRITABLE_BOOK, "server.task.announcement", messages);
        this.notifications = notifications;
        this.services = services;
        this.random = random;
    }

    // --- What is entered ------------------------------------------------------------

    @Override
    public void form(GuiForm.Builder form, TaskOptions values) {
        form.message(text("server.task.announcement.hint"))
                .choice(CHANNEL, text("server.task.announcement.channel"),
                        choices("server.task.announcement.channels", "chat", TITLE, ACTIONBAR), values.text(CHANNEL))
                .multilineText(TEXTS, text("server.task.announcement.texts"), values.text(TEXTS), MAX_LENGTH, 6)
                .choice(ORDER, text("server.task.announcement.order"),
                        choices("server.task.announcement.orders", "in-turn", RANDOM), values.text(ORDER))
                .number(MIN_PLAYERS, text("server.task.announcement.min-players"), 1, 50, 1, minPlayers(values))
                .choice(SOUND, text("server.task.announcement.sound"), sounds(), values.text(SOUND));
    }

    private List<GuiForm.Option> sounds() {
        List<GuiForm.Option> options = new ArrayList<>();
        for (int i = 0; i < SOUNDS.size(); i++) {
            options.add(new GuiForm.Option(SOUNDS.get(i), text("server.task.announcement.sounds." + (i + 1))));
        }
        return orKeep(text("server.task.announcement.sounds.none"), options);
    }

    @Override
    public TaskOptions read(GuiForm.Response response) {
        return TaskOptions.NONE.with(CHANNEL, response.choice(CHANNEL))
                .with(TEXTS, response.text(TEXTS))
                .with(ORDER, response.choice(ORDER))
                .with(MIN_PLAYERS, Math.round(response.number(MIN_PLAYERS)))
                .with(SOUND, chosen(response, SOUND));
    }

    @Override
    public Optional<ValidationError> check(TaskOptions options) {
        List<String> texts = options.lines(TEXTS);
        if (texts.isEmpty()) {
            return invalid("server.task.announcement.text-missing");
        }
        if (texts.size() > MAX_TEXTS) {
            return invalid("server.task.announcement.too-many-texts", String.valueOf(MAX_TEXTS));
        }
        return texts.stream().anyMatch(text -> text.length() > MAX_TEXT_LENGTH)
                ? invalid("server.task.announcement.text-too-long", String.valueOf(MAX_TEXT_LENGTH)) : Optional.empty();
    }

    private static int minPlayers(TaskOptions options) {
        return Math.max(1, options.number(MIN_PLAYERS, 1));
    }

    // --- What people read ---------------------------------------------------------------

    @Override
    public String summary(TaskOptions options) {
        String count = String.valueOf(options.lines(TEXTS).size());
        return switch (options.text(CHANNEL)) {
            case TITLE -> plain("server.task.announcement.what.title", count);
            case ACTIONBAR -> plain("server.task.announcement.what.actionbar", count);
            default -> plain("server.task.announcement.what.chat", count);
        };
    }

    @Override
    public List<Component> details(TaskOptions options) {
        List<String> texts = options.lines(TEXTS);
        List<Component> lines = new ArrayList<>(preview(texts).stream().map(ComponentMessages::render).toList());
        if (texts.size() > 1) {
            lines.add(text(options.text(ORDER).equals(RANDOM)
                    ? "server.task.announcement.at-random" : "server.task.announcement.in-turn"));
        }
        if (minPlayers(options) > 1) {
            lines.add(text("server.task.announcement.from-players", String.valueOf(minPlayers(options))));
        }
        return lines;
    }

    @Override
    public List<PermissionNode> permissions(TaskOptions options) {
        return List.of(ServerPermissions.BROADCAST);
    }

    @Override
    public boolean routine() {
        return true;
    }

    // --- Running ----------------------------------------------------------------------------

    @Override
    public Optional<TaskOutcome> skip(TaskOptions options) {
        int online = visiblyOnline();
        if (online <= 0) {
            return Optional.of(TaskOutcome.skipped(MessageKey.of("server.task.announcement.nobody-online")));
        }
        return online >= minPlayers(options) ? Optional.empty()
                : Optional.of(TaskOutcome.skipped(MessageKey.of("server.task.announcement.too-few-players"), minPlayers(options)));
    }

    @Override
    public TaskRun start(TaskStart start) {
        TaskOptions options = start.options();
        List<String> texts = options.lines(TEXTS);
        if (texts.isEmpty()) {
            return TaskRun.of(TaskOutcome.failed(MessageKey.of("server.task.announcement.text-missing")));
        }
        int index = next(texts.size(), options.text(ORDER).equals(RANDOM), start.memory());
        start.remember(index);
        show(options.text(CHANNEL), texts.get(index));
        play(options.text(SOUND));
        int online = visiblyOnline();
        return TaskRun.of(texts.size() == 1 ? TaskOutcome.done(MessageKey.of("server.task.announcement.shown"), online)
                : TaskOutcome.done(MessageKey.of("server.task.announcement.shown-text"), online, index + 1, texts.size()));
    }

    /** Vanished staff do not count: "at least 5 players" must not give them away. */
    private int visiblyOnline() {
        return Bukkit.getOnlinePlayers().size() - services.get(PlayerStatus.class).map(PlayerStatus::vanishedOnline).orElse(0);
    }

    private int next(int count, boolean atRandom, int last) {
        if (!atRandom || count == 1) {
            return Math.floorMod(last + 1, count);
        }
        if (last < 0 || last >= count) {
            return random.nextInt(count);
        }
        // Any but the last one - the same text twice in a row reads like a mistake.
        int pick = random.nextInt(count - 1);
        return pick >= last ? pick + 1 : pick;
    }

    private void show(String channel, String text) {
        switch (channel) {
            case TITLE -> {
                String[] parts = text.split("\\|", 2);
                notifications.broadcastTitle(ComponentMessages.render(parts[0].trim()),
                        parts.length < 2 ? Component.empty() : ComponentMessages.render(parts[1].trim()),
                        TITLE_FADE_IN, TITLE_STAY, TITLE_FADE_OUT);
            }
            case ACTIONBAR -> notifications.broadcastActionBar(ComponentMessages.render(text));
            default -> notifications.broadcast(ComponentMessages.render(text));
        }
    }

    private static void play(String key) {
        if (key.isEmpty()) {
            return;
        }
        Sound sound;
        try {
            sound = Sound.sound(Key.key(key), Sound.Source.MASTER, 1f, 1f);
        } catch (InvalidKeyException e) {
            return; // edited in the database; the message matters more
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.playSound(sound);
        }
    }
}
