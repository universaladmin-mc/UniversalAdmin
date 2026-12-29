package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * What a task may be: who may use which kind, and whether what was entered
 * makes sense. The forms and the actions ask the same rules, so a form can
 * say what is wrong before it is sent.
 */
public final class TaskRules {

    private final TaskKindRegistry kinds;
    private final ScheduleTexts texts;

    public TaskRules(TaskKindRegistry kinds, ScheduleTexts texts) {
        this.kinds = kinds;
        this.texts = texts;
    }

    public List<TaskKind> kinds() {
        return kinds.kinds();
    }

    public Optional<TaskKind> kind(Key id) {
        return kinds.get(id);
    }

    /** Whether someone with {@code permissions} may plan the usual task of this kind. */
    public boolean mayUse(TaskKind kind, Predicate<PermissionNode> permissions) {
        return kind.permissions(kind.usual()).stream().allMatch(permissions);
    }

    /** Why such a task cannot be planned or started by someone with {@code permissions}, if so. */
    public Optional<ValidationError> checkUse(Key kindId, TaskOptions options, Predicate<PermissionNode> permissions) {
        Optional<TaskKind> found = kinds.get(kindId);
        if (found.isEmpty()) {
            return error(FailureReason.CONFLICT, "schedule.error.kind-unknown", kindId.toString());
        }
        TaskKind kind = found.get();
        return kind.unavailable().map(reason -> ValidationError.of(FailureReason.CONFLICT, reason))
                .or(() -> kind.permissions(options).stream().filter(permissions.negate()).findFirst()
                        .flatMap(missing -> error(FailureReason.NOT_PERMITTED, "schedule.error.not-allowed", missing.value())));
    }

    /** What is wrong with the first form - the name and what should happen. */
    public Optional<ValidationError> checkTask(String name, TaskKind kind, TaskOptions options) {
        if (name == null || ScheduledTask.slug(name).isEmpty()) {
            return invalid("schedule.error.name-missing");
        }
        return name.length() > ScheduledTask.MAX_NAME_LENGTH
                ? invalid("schedule.error.name-too-long", String.valueOf(ScheduledTask.MAX_NAME_LENGTH)) : kind.check(options);
    }

    /** What is wrong with the time plan, for this kind of task. */
    public Optional<ValidationError> checkPlan(SchedulePlan plan, TaskKind kind, TaskOptions options, Instant now, ZoneId zone) {
        if (plan instanceof SchedulePlan.Once && PlanCalculator.next(plan, now, zone).isEmpty()) {
            return invalid("schedule.error.time-past");
        }
        if (plan.shortestGap().compareTo(kind.shortestInterval()) < 0) {
            return invalid("schedule.error.too-often", texts.duration(kind.shortestInterval()));
        }
        return kind.lead(options).compareTo(plan.shortestGap()) >= 0 ? invalid("schedule.error.warning-too-long") : Optional.empty();
    }

    private static Optional<ValidationError> invalid(String key, Object... args) {
        return error(FailureReason.VALIDATION, key, args);
    }

    private static Optional<ValidationError> error(FailureReason reason, String key, Object... args) {
        return Optional.of(ValidationError.of(reason, MessageKey.of(key), args));
    }
}
