package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.chat.action.ChatActions;
import dev.universaladmin.modules.performance.action.ClearEntitiesAction;
import dev.universaladmin.modules.server.action.ServerActionIds;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * What a task may be: which kinds there are on this server, who may use
 * them, and whether what was entered makes sense. The forms and the actions
 * ask the same rules, so a form can say what is wrong before it is sent.
 */
public final class TaskRules {

    static final int MAX_TEXTS = 50;
    static final int MAX_TEXT_LENGTH = 1000;
    static final int MAX_COMMANDS = 20;
    /** A server that restarts more often than this has another problem. */
    static final Duration SHORTEST_RESTART_INTERVAL = Duration.ofHours(1);

    private final ActionRegistry actions;
    private final SettingsService settings;

    public TaskRules(ActionRegistry actions, SettingsService settings) {
        this.actions = actions;
        this.settings = settings;
    }

    // --- What there is ------------------------------------------------------------

    /** The kinds that exist here: the module behind it is on, console commands are allowed. */
    public List<TaskKind> kinds() {
        return Arrays.stream(TaskKind.values()).filter(this::exists).toList();
    }

    public boolean exists(TaskKind kind) {
        return kind == TaskKind.COMMANDS ? settings.get(ScheduleSettings.CONSOLE_COMMANDS)
                : kind == TaskKind.ANNOUNCEMENT || actions.get(action(kind)).isPresent();
    }

    /** Whether someone with {@code permissions} may plan something of this kind at all. */
    public boolean mayUse(TaskKind kind, Predicate<PermissionNode> permissions) {
        if (kind == TaskKind.WORLD) {
            return List.of(WorldActionIds.SET_TIME, WorldActionIds.SET_WEATHER, WorldActionIds.SET_DIFFICULTY).stream()
                    .anyMatch(action -> permission(action).filter(permissions.negate()).isEmpty());
        }
        return kind == TaskKind.COMMANDS ? permissions.test(SchedulePermissions.COMMANDS)
                : permission(action(kind)).filter(permissions.negate()).isEmpty();
    }

    /** What an actor needs besides {@link SchedulePermissions#MANAGE} to plan or start {@code action}. */
    List<PermissionNode> permissions(TaskAction action) {
        return switch (action) {
            case TaskAction.Commands ignored -> List.of(SchedulePermissions.COMMANDS);
            case TaskAction.WorldSettings world -> {
                List<ActionId> used = new ArrayList<>();
                if (world.time() != null) {
                    used.add(WorldActionIds.SET_TIME);
                }
                if (world.weather() != null) {
                    used.add(WorldActionIds.SET_WEATHER);
                }
                if (world.difficulty() != null) {
                    used.add(WorldActionIds.SET_DIFFICULTY);
                }
                yield used.stream().map(this::permission).flatMap(Optional::stream).toList();
            }
            default -> permission(action(action.kind())).stream().toList();
        };
    }

    private Optional<PermissionNode> permission(ActionId action) {
        return actions.get(action).map(definition -> definition.permission());
    }

    /** The action of the module that does this kind of thing - its permission guards the task too. */
    private static ActionId action(TaskKind kind) {
        return switch (kind) {
            case ANNOUNCEMENT -> ServerActionIds.BROADCAST_MESSAGE;
            case RESTART -> ServerActionIds.RESTART;
            case STOP -> ServerActionIds.SHUTDOWN;
            case MAINTENANCE -> ServerActionIds.MAINTENANCE_ENABLE;
            case CLEAR_CHAT -> ChatActions.CLEAR;
            case CLEAR_ENTITIES -> ClearEntitiesAction.ID;
            case WORLD -> WorldActionIds.SET_TIME;
            case COMMANDS -> throw new IllegalArgumentException("Console commands belong to no action");
        };
    }

    // --- What was entered ------------------------------------------------------------

    /** Why {@code action} cannot be planned or started by someone with {@code permissions}, if so. */
    public Optional<ValidationError> checkUse(TaskAction action, Predicate<PermissionNode> permissions) {
        if (!exists(action.kind())) {
            return error(FailureReason.CONFLICT, action.kind() == TaskKind.COMMANDS
                    ? "schedule.error.commands-off" : "schedule.error.kind-unavailable");
        }
        return permissions(action).stream().filter(permissions.negate()).findFirst()
                .flatMap(missing -> error(FailureReason.NOT_PERMITTED, "schedule.error.not-allowed", missing.value()));
    }

    /** What is wrong with the first form - the name and what should happen. */
    public Optional<ValidationError> checkAction(String name, TaskAction action) {
        if (name == null || ScheduledTask.slug(name).isEmpty()) {
            return invalid("schedule.error.name-missing");
        }
        if (name.length() > ScheduledTask.MAX_NAME_LENGTH) {
            return invalid("schedule.error.name-too-long", String.valueOf(ScheduledTask.MAX_NAME_LENGTH));
        }
        return switch (action) {
            case TaskAction.Announcement announcement -> {
                if (announcement.texts().isEmpty()) {
                    yield invalid("schedule.error.text-missing");
                }
                if (announcement.texts().size() > MAX_TEXTS) {
                    yield invalid("schedule.error.too-many-texts", String.valueOf(MAX_TEXTS));
                }
                yield announcement.texts().stream().anyMatch(text -> text.length() > MAX_TEXT_LENGTH)
                        ? invalid("schedule.error.text-too-long", String.valueOf(MAX_TEXT_LENGTH)) : Optional.empty();
            }
            case TaskAction.WorldSettings world -> world.time() == null && world.weather() == null && world.difficulty() == null
                    ? invalid("schedule.error.world-nothing") : Optional.empty();
            case TaskAction.Commands commands -> commands.commands().isEmpty() ? invalid("schedule.error.command-missing")
                    : commands.commands().size() > MAX_COMMANDS
                            ? invalid("schedule.error.too-many-commands", String.valueOf(MAX_COMMANDS)) : Optional.empty();
            default -> Optional.empty();
        };
    }

    /** What is wrong with the time plan, for this action. */
    public Optional<ValidationError> checkPlan(SchedulePlan plan, TaskAction action, Instant now, ZoneId zone) {
        if (plan instanceof SchedulePlan.Once && PlanCalculator.next(plan, now, zone).isEmpty()) {
            return invalid("schedule.error.time-past");
        }
        if (action instanceof TaskAction.Shutdown && plan.shortestGap().compareTo(SHORTEST_RESTART_INTERVAL) < 0) {
            return invalid("schedule.error.restart-too-often");
        }
        return action.lead().compareTo(plan.shortestGap()) >= 0 ? invalid("schedule.error.warning-too-long") : Optional.empty();
    }

    private static Optional<ValidationError> invalid(String key, Object... args) {
        return error(FailureReason.VALIDATION, key, args);
    }

    private static Optional<ValidationError> error(FailureReason reason, String key, Object... args) {
        return Optional.of(ValidationError.of(reason, MessageKey.of(key), args));
    }
}
