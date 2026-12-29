package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * What a task may be: who may use which kind, and whether what was entered
 * makes sense. The forms and the actions ask the same rules, so a form can
 * say what is wrong before it is sent.
 */
public final class TaskRules {

    private final Kinds kinds;
    private final ScheduleTexts texts;
    private final NetworkService network;
    private final boolean sharedDatabase;

    /** @param sharedDatabase whether the database is one that other servers can use, too */
    public TaskRules(Kinds kinds, ScheduleTexts texts, NetworkService network, boolean sharedDatabase) {
        this.kinds = kinds;
        this.texts = texts;
        this.network = network;
        this.sharedDatabase = sharedDatabase;
    }

    /** Whether other servers may have the same tasks without this one knowing of them: network mode is off. */
    public boolean sharedWithoutNetwork() {
        return sharedDatabase && !network.enabled();
    }

    /**
     * Whether every server on the database runs this task although nobody
     * chose that.
     *
     * @param server where it runs, {@code null} for every server
     */
    public boolean runsEverywhereUnasked(String server) {
        return server == null && sharedWithoutNetwork();
    }

    public List<TaskKind> kinds() {
        return kinds.all();
    }

    public Optional<TaskKind> kind(Key id) {
        return kinds.get(id);
    }

    /** Whether someone with {@code permissions} may plan the usual task of this kind, at least for this server. */
    public boolean mayUse(TaskKind kind, Predicate<PermissionNode> permissions) {
        return check(kind.permissions(kind.usual()), permissions).isEmpty();
    }

    /**
     * Permissions count per server in a network, and a task belongs to one
     * server or to all: whoever may do something here decides about the
     * others only with a permission for that - whatever they do with the task.
     *
     * @param server where it runs, {@code null} for every server
     */
    public Optional<ValidationError> checkServer(String server, Predicate<PermissionNode> permissions) {
        boolean onlyHere = !network.enabled() || server != null && server.equalsIgnoreCase(network.serverName());
        return onlyHere || permissions.test(SchedulePermissions.NETWORK) ? Optional.empty()
                : error(FailureReason.NOT_PERMITTED, "schedule.error.other-servers", SchedulePermissions.NETWORK.value());
    }

    /**
     * What {@code permissions} lack for a task with these options, if anything.
     *
     * @param server where it runs, {@code null} for every server
     */
    public Optional<ValidationError> checkPermissions(TaskKind kind, TaskOptions options, String server, Predicate<PermissionNode> permissions) {
        return checkServer(server, permissions)
                .or(() -> check(kind.permissions(options), permissions))
                .or(() -> network.enabled() && server == null ? check(kind.permissionsEverywhere(options), permissions) : Optional.empty());
    }

    private static Optional<ValidationError> check(List<PermissionNode> needed, Predicate<PermissionNode> permissions) {
        if (needed == null) {
            // Nobody knows what it takes, so nobody has it.
            return Optional.of(ValidationError.of(FailureReason.CONFLICT, Kinds.BROKEN));
        }
        return needed.stream().filter(permissions.negate()).findFirst()
                .flatMap(missing -> error(FailureReason.NOT_PERMITTED, "schedule.error.not-allowed", missing.value()));
    }

    /**
     * Why such a task cannot be planned or started by someone with {@code permissions}, if so.
     *
     * @param server where it runs, {@code null} for every server
     */
    public Optional<ValidationError> checkUse(Key kindId, TaskOptions options, String server, Predicate<PermissionNode> permissions) {
        Optional<TaskKind> found = kinds.get(kindId);
        if (found.isEmpty()) {
            return error(FailureReason.CONFLICT, "schedule.error.kind-unknown", kindId.toString());
        }
        TaskKind kind = found.get();
        return kind.unavailable().map(reason -> ValidationError.of(FailureReason.CONFLICT, reason))
                .or(() -> checkPermissions(kind, options, server, permissions));
    }

    /** What is wrong with the first form - the name and what should happen. */
    public Optional<ValidationError> checkTask(String name, TaskKind kind, TaskOptions options) {
        if (name == null || ScheduledTask.slug(name).isEmpty()) {
            return invalid("schedule.error.name-missing");
        }
        return name.length() > ScheduledTask.MAX_NAME_LENGTH
                ? invalid("schedule.error.name-too-long", String.valueOf(ScheduledTask.MAX_NAME_LENGTH)) : kind.check(options);
    }

    /**
     * Whether a one-time task would never run, because this server has only
     * just started and nothing stops it again right away. Repeated ones have
     * a later run; {@link #startsLate} tells whoever saves one.
     *
     * @param server     where it runs, {@code null} for every server
     * @param quietUntil {@link ScheduleService#quietUntil()}
     */
    public Optional<ValidationError> checkStart(SchedulePlan plan, TaskKind kind, String server, Instant now, ZoneId zone, Instant quietUntil) {
        if (!(plan instanceof SchedulePlan.Once) || !startsLate(plan, kind, server, now, zone, quietUntil)) {
            return Optional.empty();
        }
        Instant minute = quietUntil.truncatedTo(ChronoUnit.MINUTES);
        return invalid("schedule.error.just-started",
                texts.clock(minute.isBefore(quietUntil) ? minute.plus(1, ChronoUnit.MINUTES) : minute, zone));
    }

    /** Whether the next time of this plan is left out because this server has only just started. */
    public boolean startsLate(SchedulePlan plan, TaskKind kind, String server, Instant now, ZoneId zone, Instant quietUntil) {
        return kind.stopsServer() && (!network.enabled() || server == null || server.equalsIgnoreCase(network.serverName()))
                && PlanCalculator.next(plan, now, zone).filter(next -> next.isBefore(quietUntil)).isPresent();
    }

    /** What is wrong with the time plan, for this kind of task. */
    public Optional<ValidationError> checkPlan(SchedulePlan plan, TaskKind kind, TaskOptions options, Instant now, ZoneId zone) {
        if (plan instanceof SchedulePlan.Once && PlanCalculator.next(plan, now, zone).isEmpty()) {
            return invalid("schedule.error.time-past");
        }
        Duration interval = kind.shortestInterval();
        Duration lead = kind.lead(options);
        boolean tooOften = plan.shortestGap().compareTo(interval) < 0;
        boolean tooLong = lead.compareTo(plan.longestLead()) > 0;
        if (!tooOften && !tooLong) {
            return Optional.empty();
        }
        if (plan instanceof SchedulePlan.Every every && !every.even()) {
            Duration usually = Duration.ofMinutes(every.minutes());
            if (usually.compareTo(interval) >= 0 && lead.compareTo(usually) < 0) {
                // Every 61 minutes is fine for a restart; 23:23 and then 00:00 is not.
                return invalid("schedule.error.uneven-interval", texts.duration(plan.shortestGap()));
            }
        }
        return tooOften ? invalid("schedule.error.too-often", texts.duration(interval)) : invalid("schedule.error.warning-too-long");
    }

    private static Optional<ValidationError> invalid(String key, Object... args) {
        return error(FailureReason.VALIDATION, key, args);
    }

    private static Optional<ValidationError> error(FailureReason reason, String key, Object... args) {
        return Optional.of(ValidationError.of(reason, MessageKey.of(key), args));
    }
}
