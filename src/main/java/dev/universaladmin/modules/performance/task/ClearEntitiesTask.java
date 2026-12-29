package dev.universaladmin.modules.performance.task;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.performance.EntityClearFilter.Lasting;
import dev.universaladmin.modules.performance.PerformancePermissions;
import dev.universaladmin.modules.performance.action.ClearEntitiesAction;
import dev.universaladmin.modules.performance.action.ClearEntitiesInput;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.CoreTaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** Removes dropped items or monsters after a warning, with the entity clear and its safety filter. */
public final class ClearEntitiesTask extends CoreTaskKind {

    /**
     * Only things that come back by themselves: nobody looks at what is about
     * to go, so animals, boats, minecarts and holograms are no choice here.
     */
    enum Group {
        /** Dropped items. */
        ITEMS,
        /** Items, experience orbs and arrows. */
        DROPS,
        /** Monsters that spawn again. */
        HOSTILE,
        /** {@link #DROPS} and {@link #HOSTILE}. */
        BOTH;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** {@link #ITEMS}, the smallest, for anything unknown. */
        static Group of(TaskOptions options) {
            return Arrays.stream(values()).filter(group -> group.id().equals(options.text(GROUP))).findFirst().orElse(ITEMS);
        }

        /** What it stands for. The safety filter still keeps players, pets, named and protected entities. */
        Set<EntityType> types() {
            return switch (this) {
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
                    Set<EntityType> both = DROPS.types();
                    both.addAll(HOSTILE.types());
                    yield both;
                }
            };
        }
    }

    static final String GROUP = "group";
    static final String WORLD = "world";
    static final String WARN_SECONDS = "warn_seconds";
    /** Kept unless it says otherwise, so also in a task that says nothing about it. */
    static final String KEEP_HOLDERS = "keep_holders";

    private static final int USUAL_WARNING = 30;
    private static final int LONGEST_WARNING = 300;
    /** Bosses, monsters that belong to a structure, and somebody's future villager: once removed, they are gone for good. */
    private static final Set<EntityType> NEVER_BACK = EnumSet.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.ELDER_GUARDIAN,
            EntityType.SHULKER, EntityType.PIGLIN_BRUTE, EntityType.EVOKER, EntityType.VINDICATOR,
            EntityType.ZOMBIE_VILLAGER);

    private final Plugin plugin;
    private final NotificationService notifications;
    private final Logger logger;

    public ClearEntitiesTask(MessageService messages, Plugin plugin, NotificationService notifications, Logger logger) {
        super("clear-entities", Material.LAVA_BUCKET, "performance.task", messages);
        this.plugin = plugin;
        this.notifications = notifications;
        this.logger = logger;
    }

    // --- What is entered ------------------------------------------------------------

    @Override
    public TaskOptions usual() {
        return TaskOptions.NONE.with(GROUP, Group.ITEMS.id()).with(WARN_SECONDS, USUAL_WARNING).with(KEEP_HOLDERS, true);
    }

    @Override
    public void form(GuiForm.Builder form, TaskOptions values) {
        form.message(text("performance.task.hint"))
                .choice(GROUP, text("performance.task.group"),
                        choices("performance.task.groups", Arrays.stream(Group.values()).map(Group::id).toArray(String[]::new)), values.text(GROUP))
                .choice(WORLD, text("performance.task.world"), worlds(text("performance.task.all-worlds"), values.text(WORLD)), values.text(WORLD))
                .number(WARN_SECONDS, text("performance.task.warn-seconds"), 0, LONGEST_WARNING, 10, (float) lead(values).toSeconds())
                .toggle(KEEP_HOLDERS, text("performance.task.keep-holders"), keepsHolders(values));
    }

    @Override
    public TaskOptions read(GuiForm.Response response) {
        return TaskOptions.NONE.with(GROUP, response.choice(GROUP)).with(WORLD, chosen(response, WORLD))
                .with(WARN_SECONDS, Math.round(response.number(WARN_SECONDS))).with(KEEP_HOLDERS, response.toggle(KEEP_HOLDERS));
    }

    private static boolean keepsHolders(TaskOptions options) {
        return options.text(KEEP_HOLDERS).isEmpty() || options.flag(KEEP_HOLDERS);
    }

    // --- What people read ---------------------------------------------------------------

    @Override
    public String summary(TaskOptions options) {
        return plain("performance.task.what", group(options),
                options.text(WORLD).isEmpty() ? plain("performance.task.all-worlds") : options.text(WORLD));
    }

    @Override
    public List<Component> details(TaskOptions options) {
        List<Component> lines = new ArrayList<>();
        Duration warning = lead(options);
        if (!warning.isZero()) {
            lines.add(text("performance.task.warned-before", words.duration(warning)));
        }
        Group group = Group.of(options);
        if ((group == Group.HOSTILE || group == Group.BOTH) && !keepsHolders(options)) {
            lines.add(text("performance.task.holders-go"));
        }
        return lines;
    }

    private String group(TaskOptions options) {
        return plain("performance.task.groups." + Group.of(options).id());
    }

    @Override
    public List<PermissionNode> permissions(TaskOptions options) {
        return List.of(PerformancePermissions.ENTITY_CLEAR);
    }

    // --- Running ----------------------------------------------------------------------------

    @Override
    public Duration lead(TaskOptions options) {
        return Duration.ofSeconds(Math.clamp(options.number(WARN_SECONDS, 0), 0, LONGEST_WARNING));
    }

    @Override
    public TaskRun start(TaskStart start) {
        if (start.remaining().isZero()) {
            return TaskRun.of(remove(start));
        }
        broadcast(() -> plain("performance.task.soon", group(start.options()), words.duration(start.remaining())));
        BukkitTask removal = plugin.getServer().getScheduler().runTaskLater(plugin, () -> remove(start).whenComplete((outcome, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Scheduled removal of entities failed", error);
            }
            start.finished(error == null ? outcome : TaskOutcome.failed(MessageKey.of("schedule.result.error")));
        }), Math.max(1, start.remaining().toMillis() / 50));
        return TaskRun.countdown(TaskOutcome.done(MessageKey.of("performance.task.announced"), start.at()), movedTo -> {
            removal.cancel();
            broadcast(() -> plain("performance.task.cancelled"));
        });
    }

    private static CompletableFuture<TaskOutcome> remove(TaskStart start) {
        String world = start.options().text(WORLD);
        return start.<ClearEntitiesInput, Integer>run(ClearEntitiesAction.ID,
                new ClearEntitiesInput(Group.of(start.options()).types(), world.isEmpty() ? null : world,
                        keepsHolders(start.options()) ? Lasting.KEEP : Lasting.REMOVE_HOLDERS))
                .thenApply(result -> TaskOutcome.from(result, removed -> TaskOutcome.done(MessageKey.of("performance.task.done"), removed)));
    }

    /** To every player in their own language. */
    private void broadcast(Supplier<String> text) {
        Notification notification = Notification.localized(text);
        for (Player player : Bukkit.getOnlinePlayers()) {
            notifications.notifyPlayer(player.getUniqueId(), notification);
        }
    }
}
