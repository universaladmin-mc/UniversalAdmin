package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleResources;
import dev.universaladmin.modules.chat.action.ChatActions;
import dev.universaladmin.modules.performance.action.ClearEntitiesAction;
import dev.universaladmin.modules.performance.action.ClearEntitiesInput;
import dev.universaladmin.modules.server.ServerLifecycleService;
import dev.universaladmin.modules.server.action.EnableMaintenanceInput;
import dev.universaladmin.modules.server.action.ServerActionIds;
import dev.universaladmin.modules.worlds.WeatherState;
import dev.universaladmin.modules.worlds.action.SetWorldDifficultyInput;
import dev.universaladmin.modules.worlds.action.SetWorldTimeInput;
import dev.universaladmin.modules.worlds.action.SetWorldWeatherInput;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.PlayerStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandException;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Carries out tasks on the server. The one class of this module that knows
 * the others: whatever a module already does - switching maintenance,
 * removing entities, setting the time - is asked of its action, as the
 * plugin itself, so its checks, its safety filter and its audit entry are
 * the same as when staff does it.
 */
final class PaperTaskOperations implements TaskOperations {

    /** Who did it, in the audit log and in the maintenance menu. */
    static final String SYSTEM_NAME = "UniversalAdmin";

    private static final Duration TITLE_FADE_IN = Duration.ofMillis(500);
    private static final Duration TITLE_STAY = Duration.ofSeconds(5);
    private static final Duration TITLE_FADE_OUT = Duration.ofSeconds(1);
    /** Staff can still do something about a restart this many seconds away. */
    private static final int STAFF_MESSAGE_FROM = 60;
    /** Bosses, and monsters that belong to a structure: once removed, they are gone for good. */
    private static final Set<EntityType> NEVER_BACK = EnumSet.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.ELDER_GUARDIAN,
            EntityType.SHULKER, EntityType.PIGLIN_BRUTE, EntityType.EVOKER, EntityType.VINDICATOR);

    private final Plugin plugin;
    private final ModuleResources resources;
    private final ServiceRegistry services;
    private final ActionExecutor actions;
    private final NotificationService notifications;
    private final MessageService messages;
    private final ScheduleTexts texts;
    private final SettingsService settings;
    private final TaskScheduler scheduler;
    private final Clock clock;
    private final Supplier<ZoneId> zone;
    private final Logger logger;
    private final Random random = new Random();

    PaperTaskOperations(Plugin plugin, ModuleResources resources, ServiceRegistry services, ActionExecutor actions,
            NotificationService notifications, MessageService messages, ScheduleTexts texts, SettingsService settings,
            TaskScheduler scheduler, Clock clock, Supplier<ZoneId> zone, Logger logger) {
        this.plugin = plugin;
        this.resources = resources;
        this.services = services;
        this.actions = actions;
        this.notifications = notifications;
        this.messages = messages;
        this.texts = texts;
        this.settings = settings;
        this.scheduler = scheduler;
        this.clock = clock;
        this.zone = zone;
        this.logger = logger;
    }

    static ActionContext systemContext() {
        return new ActionContext(Actor.system(SYSTEM_NAME), Source.SYSTEM);
    }

    @Override
    public Optional<RunOutcome> skipReason(TaskAction action) {
        if (!(action instanceof TaskAction.Announcement announcement)) {
            return Optional.empty();
        }
        int online = visiblyOnline();
        if (online <= 0) {
            return Optional.of(RunOutcome.skipped("schedule.result.nobody-online"));
        }
        return online >= announcement.minPlayers() ? Optional.empty()
                : Optional.of(RunOutcome.skipped("schedule.result.too-few-players", announcement.minPlayers()));
    }

    @Override
    public Started start(ScheduledTask task, int rotation, Duration remaining, Consumer<RunOutcome> later) {
        return switch (task.action()) {
            case TaskAction.Announcement announcement -> announce(announcement, rotation);
            case TaskAction.Shutdown shutdown -> shutDown(task, shutdown, rotation, remaining, later);
            case TaskAction.ClearEntities clear -> clearEntities(clear, rotation, remaining, later);
            case TaskAction.Maintenance maintenance -> done(maintenance.on()
                    ? run(ServerActionIds.MAINTENANCE_ENABLE, new EnableMaintenanceInput(maintenance.reason(), null, maintenance.kick()),
                            RunOutcome.done("schedule.result.maintenance-on"))
                    : run(ServerActionIds.MAINTENANCE_DISABLE, null, RunOutcome.done("schedule.result.maintenance-off")), rotation);
            case TaskAction.ClearChat ignored -> done(run(ChatActions.CLEAR, null, RunOutcome.done("schedule.result.chat-cleared")), rotation);
            case TaskAction.WorldSettings world -> done(applyWorldSettings(world), rotation);
            case TaskAction.Commands commands -> done(CompletableFuture.completedFuture(runCommands(commands)), rotation);
        };
    }

    private static Started done(CompletableFuture<RunOutcome> outcome, int rotation) {
        return new Started(outcome, rotation, null);
    }

    // --- Announcement --------------------------------------------------------------

    private Started announce(TaskAction.Announcement announcement, int rotation) {
        int index = nextText(announcement, rotation);
        String text = announcement.texts().get(index);
        switch (announcement.channel()) {
            case CHAT -> notifications.broadcast(ComponentMessages.render(text));
            case ACTIONBAR -> notifications.broadcastActionBar(ComponentMessages.render(text));
            case TITLE -> {
                String[] parts = text.split("\\|", 2);
                notifications.broadcastTitle(ComponentMessages.render(parts[0].trim()),
                        parts.length < 2 ? Component.empty() : ComponentMessages.render(parts[1].trim()),
                        TITLE_FADE_IN, TITLE_STAY, TITLE_FADE_OUT);
            }
        }
        if (announcement.sound() != null) {
            Sound sound = Sound.sound(Key.key(announcement.sound()), Sound.Source.MASTER, 1f, 1f);
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.playSound(sound);
            }
        }
        int online = visiblyOnline();
        return done(CompletableFuture.completedFuture(announcement.texts().size() == 1
                ? RunOutcome.done("schedule.result.announced", online)
                : RunOutcome.done("schedule.result.announced-text", online, index + 1, announcement.texts().size())), index);
    }

    /** Vanished staff do not count: "at least 5 players" must not give them away. */
    private int visiblyOnline() {
        return Bukkit.getOnlinePlayers().size() - services.get(PlayerStatus.class).map(PlayerStatus::vanishedOnline).orElse(0);
    }

    private int nextText(TaskAction.Announcement announcement, int last) {
        int count = announcement.texts().size();
        if (count == 1) {
            return 0;
        }
        if (announcement.order() == TaskAction.Order.IN_TURN || last < 0 || last >= count) {
            return announcement.order() == TaskAction.Order.IN_TURN ? (last + 1) % count : random.nextInt(count);
        }
        // Any but the last one - the same text twice in a row reads like a mistake.
        int pick = random.nextInt(count - 1);
        return pick >= last ? pick + 1 : pick;
    }

    // --- Restart and stop ------------------------------------------------------------

    private Started shutDown(ScheduledTask task, TaskAction.Shutdown shutdown, int rotation, Duration remaining, Consumer<RunOutcome> later) {
        Optional<ServerLifecycleService> found = services.get(ServerLifecycleService.class);
        if (found.isEmpty()) {
            return done(CompletableFuture.completedFuture(RunOutcome.failed("schedule.error.kind-unavailable")), rotation);
        }
        ServerLifecycleService lifecycle = found.get();
        Instant at = clock.instant().plus(remaining);
        // Rounded up: a countdown of a minute begins a moment after the mark, with 59.9 seconds left.
        long seconds = Math.ceilDiv(remaining.toMillis(), 1000L);
        boolean started = lifecycle.schedule(
                shutdown.restart() ? ServerLifecycleService.PendingAction.RESTART : ServerLifecycleService.PendingAction.SHUTDOWN,
                task.name(), remaining, shutdown.warnings(), new ServerLifecycleService.CountdownListener() {
                    @Override
                    public void warned(int remainingSeconds) {
                        // The first warning usually is the start, and staff was told about that already.
                        if (remainingSeconds >= STAFF_MESSAGE_FROM && remainingSeconds < seconds) {
                            tellStaff(task, shutdown, at, Duration.ofSeconds(remainingSeconds));
                        }
                    }

                    @Override
                    public void cancelled() {
                        later.accept(RunOutcome.skipped("schedule.result.countdown-cancelled"));
                    }
                });
        if (!started) {
            return done(CompletableFuture.completedFuture(RunOutcome.failed("server.action.already-pending")), rotation);
        }
        if (seconds >= STAFF_MESSAGE_FROM) {
            tellStaff(task, shutdown, at, remaining);
        }
        return new Started(CompletableFuture.completedFuture(RunOutcome.done(
                shutdown.restart() ? "schedule.result.restart-started" : "schedule.result.stop-started", texts.clock(at, zone.get()))),
                rotation, movedTo -> {
                    if (movedTo == null) {
                        lifecycle.cancel();
                    } else {
                        lifecycle.cancel(() -> messages.get(MessageKey.of(
                                shutdown.restart() ? "schedule.broadcast.restart-moved" : "schedule.broadcast.stop-moved"),
                                texts.clock(movedTo, zone.get())));
                    }
                });
    }

    private void tellStaff(ScheduledTask task, TaskAction.Shutdown shutdown, Instant at, Duration remaining) {
        notifications.notifyStaff(SchedulePermissions.MANAGE, Notification.localized(() -> messages.get(
                MessageKey.of(shutdown.restart() ? "schedule.notify.restart" : "schedule.notify.stop"), task.name(),
                texts.clock(at, zone.get()), texts.duration(remaining), String.valueOf(task.id()))));
    }

    // --- Entities ----------------------------------------------------------------------

    private Started clearEntities(TaskAction.ClearEntities clear, int rotation, Duration remaining, Consumer<RunOutcome> later) {
        if (remaining.isZero()) {
            return done(removeEntities(clear), rotation);
        }
        notifications.broadcast(text("schedule.broadcast.clear-soon", texts.group(clear.group()), texts.duration(remaining)));
        BukkitTask removal = plugin.getServer().getScheduler().runTaskLater(plugin, () -> removeEntities(clear)
                .whenComplete((outcome, error) -> scheduler.runOnMainThread(() -> {
                    if (error != null) {
                        logger.log(Level.SEVERE, "Scheduled removal of entities failed", error);
                    }
                    later.accept(error == null ? outcome : RunOutcome.failed("schedule.result.error"));
                })), Math.max(1, remaining.toMillis() / 50));
        resources.task(removal);
        return new Started(CompletableFuture.completedFuture(
                RunOutcome.done("schedule.result.clear-announced", texts.clock(clock.instant().plus(remaining), zone.get()))),
                rotation, movedTo -> {
                    removal.cancel();
                    notifications.broadcast(text("schedule.broadcast.clear-cancelled"));
                });
    }

    private CompletableFuture<RunOutcome> removeEntities(TaskAction.ClearEntities clear) {
        return actions.<ClearEntitiesInput, Integer>execute(ClearEntitiesAction.ID, systemContext(),
                new ClearEntitiesInput(types(clear.group()), clear.world())).thenApply(result -> switch (result) {
                    case ActionResult.Success<Integer> success -> RunOutcome.done("schedule.result.entities-cleared", success.value());
                    case ActionResult.Failure<Integer> failure -> RunOutcome.failed(failure);
                });
    }

    /** What a group stands for. The performance module's filter still keeps players, pets, named and protected entities. */
    static Set<EntityType> types(TaskAction.EntityGroup group) {
        return switch (group) {
            case ITEMS -> EnumSet.of(EntityType.ITEM);
            case DROPS -> EnumSet.of(EntityType.ITEM, EntityType.EXPERIENCE_ORB, EntityType.ARROW, EntityType.SPECTRAL_ARROW);
            case HOSTILE -> {
                Set<EntityType> hostile = EnumSet.noneOf(EntityType.class);
                for (EntityType type : EntityType.values()) {
                    if (type.getEntityClass() != null && Enemy.class.isAssignableFrom(type.getEntityClass()) && !NEVER_BACK.contains(type)) {
                        hostile.add(type);
                    }
                }
                yield hostile;
            }
            case BOTH -> {
                Set<EntityType> both = EnumSet.copyOf(types(TaskAction.EntityGroup.DROPS));
                both.addAll(types(TaskAction.EntityGroup.HOSTILE));
                yield both;
            }
        };
    }

    // --- Worlds, maintenance, commands ----------------------------------------------------

    private CompletableFuture<RunOutcome> applyWorldSettings(TaskAction.WorldSettings wanted) {
        List<World> worlds = new ArrayList<>();
        if (wanted.world() == null) {
            worlds.addAll(Bukkit.getWorlds());
        } else {
            World world = Bukkit.getWorld(wanted.world());
            if (world == null) {
                return CompletableFuture.completedFuture(RunOutcome.failed("schedule.error.no-world", wanted.world()));
            }
            worlds.add(world);
        }
        if (wanted.world() == null && wanted.difficulty() == null) {
            // Only the overworld has a time of day and weather; "all worlds" leaves the others out.
            worlds.removeIf(world -> world.getEnvironment() != World.Environment.NORMAL);
        }
        RunOutcome done = RunOutcome.done("schedule.result.world", worlds.size());
        CompletableFuture<RunOutcome> all = CompletableFuture.completedFuture(done);
        for (World world : worlds) {
            boolean sky = wanted.world() != null || world.getEnvironment() == World.Environment.NORMAL;
            if (wanted.time() != null && sky) {
                all = firstFailure(all, run(WorldActionIds.SET_TIME, new SetWorldTimeInput(world.getName(), wanted.time()), done));
            }
            if (wanted.weather() != null && sky) {
                all = firstFailure(all, run(WorldActionIds.SET_WEATHER,
                        new SetWorldWeatherInput(world.getName(), WeatherState.valueOf(wanted.weather().name())), done));
            }
            if (wanted.difficulty() != null) {
                all = firstFailure(all, run(WorldActionIds.SET_DIFFICULTY,
                        new SetWorldDifficultyInput(world.getName(), wanted.difficulty()), done));
            }
        }
        return all;
    }

    private static CompletableFuture<RunOutcome> firstFailure(CompletableFuture<RunOutcome> before, CompletableFuture<RunOutcome> next) {
        return before.thenCombine(next, (first, second) -> first.status() == RunOutcome.Status.FAILED ? first : second);
    }

    private RunOutcome runCommands(TaskAction.Commands commands) {
        // Asked again at every run: switched off in config.yml, existing tasks stop running commands as well.
        if (!settings.get(ScheduleSettings.CONSOLE_COMMANDS)) {
            return RunOutcome.failed("schedule.error.commands-off");
        }
        RunOutcome failure = null;
        for (String command : commands.commands()) {
            try {
                if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command) && failure == null) {
                    failure = RunOutcome.failed("schedule.result.command-failed", command);
                }
            } catch (CommandException e) {
                logger.log(Level.WARNING, e, () -> "The scheduled command \"" + command + "\" failed");
                failure = failure != null ? failure : RunOutcome.failed("schedule.result.command-failed", command);
            }
        }
        return failure != null ? failure : RunOutcome.done("schedule.result.commands", commands.commands().size());
    }

    private <I> CompletableFuture<RunOutcome> run(ActionId id, I input, RunOutcome done) {
        return actions.<I, Object>execute(id, systemContext(), input).thenApply(result -> switch (result) {
            case ActionResult.Success<Object> ignored -> done;
            case ActionResult.Failure<Object> failure -> RunOutcome.failed(failure);
        });
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
