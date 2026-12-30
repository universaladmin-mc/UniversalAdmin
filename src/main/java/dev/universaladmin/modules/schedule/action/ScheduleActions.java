package dev.universaladmin.modules.schedule.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduleService;
import dev.universaladmin.modules.schedule.ScheduleTexts;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskChange;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.modules.schedule.TaskRules;
import dev.universaladmin.modules.schedule.TaskView;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Everything that happens to a task: creating, changing, running, skipping,
 * deleting. {@link ScheduleService} belongs to the main thread, so each of
 * them goes there first.
 */
public final class ScheduleActions {

    public static final ActionId CREATE = ActionId.core("schedule.create");
    public static final ActionId EDIT = ActionId.core("schedule.edit");
    public static final ActionId DELETE = ActionId.core("schedule.delete");
    public static final ActionId ENABLE = ActionId.core("schedule.enable");
    public static final ActionId DISABLE = ActionId.core("schedule.disable");
    public static final ActionId RUN = ActionId.core("schedule.run");
    public static final ActionId SKIP = ActionId.core("schedule.skip");
    public static final ActionId POSTPONE = ActionId.core("schedule.postpone");

    /** Under this name the result of changing or deleting a task holds the task as it was before - for the audit log. */
    public static final String BEFORE = "before";

    /** @param name the task's name, for the audit log - it may be gone when the entry is written */
    public record TaskInput(long id, String name) {

        public static TaskInput of(ScheduledTask task) {
            return new TaskInput(task.id(), task.name());
        }
    }

    /** @param shown the task as the form showed it at first - if it has changed since, nothing is saved */
    public record EditInput(long id, TaskDraft shown, TaskDraft draft) {
    }

    /** @param remaining until the planned moment; {@code null} for a run by hand */
    public record RunInput(long id, String name, Duration remaining) {

        public static RunInput byHand(ScheduledTask task) {
            return new RunInput(task.id(), task.name(), null);
        }
    }

    /**
     * @param run the run that is meant, as somebody saw it in a message or a menu; {@code null} for whatever is next.
     *            Otherwise two people clicking on the same "skip" would skip two runs
     */
    public record SkipInput(long id, String name, Instant run) {
    }

    /** @param run as for {@link SkipInput} */
    public record PostponeInput(long id, String name, Duration by, Instant run) {
    }

    private ScheduleActions() {
    }

    /** The shape all of them share: an id, and work on the main thread. */
    private abstract static class ScheduleAction<I, R> implements Action<I, R> {

        private final ActionId id;
        private final TaskScheduler scheduler;
        protected final ScheduleService schedule;

        ScheduleAction(ActionId id, ScheduleService schedule, TaskScheduler scheduler) {
            this.id = id;
            this.schedule = schedule;
            this.scheduler = scheduler;
        }

        @Override
        public final ActionId id() {
            return id;
        }

        @Override
        public final CompletableFuture<ActionResult<R>> execute(ActionContext context, I input) {
            return scheduler.supplyOnMainThread((Supplier<CompletableFuture<ActionResult<R>>>) () -> onMainThread(context, input))
                    .thenCompose(Function.identity());
        }

        protected abstract CompletableFuture<ActionResult<R>> onMainThread(ActionContext context, I input);

        protected final CompletableFuture<ActionResult<R>> unknown(long id) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    ActionResult.FailureReason.NOT_FOUND, MessageKey.of("schedule.error.unknown"), String.valueOf(id)));
        }

        /** Deleted by somebody else, perhaps on another server, while this was on its way. */
        protected static <R> ActionResult<R> gone(String name) {
            return ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of("schedule.error.gone"), name);
        }

        /** Somebody else changed it, perhaps on another server, since whoever this is for looked at it. */
        protected static <R> ActionResult<R> changedMeanwhile(ScheduledTask now) {
            return ActionResult.failure(ActionResult.FailureReason.CONFLICT, MessageKey.of("schedule.error.changed-meanwhile"), now.name());
        }

        protected final CompletableFuture<ActionResult<R>> refused(ValidationError error) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    error.reason(), error.messageKey(), error.messageArgs().toArray()));
        }
    }

    /** Creating and editing: the same checks, and the plan in words in the answer. */
    private abstract static class SaveAction<I> extends ScheduleAction<I, ScheduledTask> {

        protected final TaskRules rules;
        private final ScheduleTexts texts;

        SaveAction(ActionId id, ScheduleService schedule, TaskRules rules, ScheduleTexts texts, TaskScheduler scheduler) {
            super(id, schedule, scheduler);
            this.rules = rules;
            this.texts = texts;
        }

        /** @param before the plan so far, or {@code null}: a one-time task that is over can still be renamed */
        protected final Optional<ValidationError> check(ActionContext context, TaskDraft draft, long id, SchedulePlan before) {
            Optional<ValidationError> refusal = rules.checkUse(draft.kind(), draft.options(), draft.server(), context.actor()::hasPermission);
            Optional<TaskKind> kind = rules.kind(draft.kind());
            if (refusal.isPresent() || kind.isEmpty()) {
                return refusal;
            }
            return rules.checkTask(draft.name(), kind.get(), draft.options())
                    .or(() -> draft.plan() instanceof SchedulePlan.Once && draft.plan().equals(before) ? Optional.empty()
                            : rules.checkPlan(draft.plan(), kind.get(), draft.options(), schedule.now(), schedule.zone())
                                    .or(() -> rules.checkStart(draft.plan(), kind.get(), draft.server(),
                                            schedule.now(), schedule.zone(), schedule.quietUntil())))
                    .or(() -> !schedule.nameTaken(draft.name(), id) ? Optional.empty() : Optional.of(ValidationError.of(
                            ActionResult.FailureReason.CONFLICT, MessageKey.of("schedule.error.name-taken"), draft.name())));
        }

        /** @param before the task so far, or {@code null} for a new one */
        protected final ActionResult<ScheduledTask> saved(ScheduledTask task, ScheduledTask before, String key, String locale) {
            // The database answers on its own thread, which does not know who asked in which language.
            return LocaleScope.call(locale, () -> {
                String plan = texts.plan(task.plan());
                Optional<Instant> later = schedule.task(task.id()).filter(view -> view.next() != null && view.kind() != null
                        && rules.startsLate(task.plan(), view.kind(), task.server(), schedule.now(), schedule.zone(), schedule.quietUntil()))
                        .map(TaskView::next);
                Object everywhere = rules.runsEverywhereUnasked(task.server()) ? MessageKey.of("schedule.done.shared") : "";
                return new ActionResult.Success<>(task, before == null ? Map.of() : Map.of(BEFORE, before),
                        MessageKey.of(later.isEmpty() ? key : key + "-later"), later.isEmpty() ? List.of(task.name(), plan, everywhere)
                                : List.of(task.name(), plan, texts.moment(later.get(), schedule.now(), schedule.zone()), everywhere));
            });
        }
    }

    public static final class Create extends SaveAction<TaskDraft> {

        public Create(ScheduleService schedule, TaskRules rules, ScheduleTexts texts, TaskScheduler scheduler) {
            super(CREATE, schedule, rules, texts, scheduler);
        }

        @Override
        protected CompletableFuture<ActionResult<ScheduledTask>> onMainThread(ActionContext context, TaskDraft draft) {
            String locale = LocaleScope.current();
            return check(context, draft, 0, null).map(this::refused).orElseGet(() -> schedule.create(draft, context.actor().displayName())
                    .thenApply(task -> saved(task, null, "schedule.done.created", locale)));
        }
    }

    public static final class Edit extends SaveAction<EditInput> {

        public Edit(ScheduleService schedule, TaskRules rules, ScheduleTexts texts, TaskScheduler scheduler) {
            super(EDIT, schedule, rules, texts, scheduler);
        }

        @Override
        protected CompletableFuture<ActionResult<ScheduledTask>> onMainThread(ActionContext context, EditInput input) {
            Optional<TaskView> found = schedule.task(input.id());
            if (found.isEmpty()) {
                return unknown(input.id());
            }
            String locale = LocaleScope.current();
            // Taking a task away from another server is as much as giving it one.
            return rules.checkServer(found.get().task().server(), context.actor()::hasPermission)
                    .or(() -> check(context, input.draft(), input.id(), found.get().task().plan())).map(this::refused)
                    .orElseGet(() -> schedule.edit(input.id(), input.shown(), input.draft()).thenApply(change -> switch (change) {
                        case TaskChange.Saved done -> saved(done.task(), done.before(), "schedule.done.edited", locale);
                        case TaskChange.ChangedMeanwhile meanwhile -> changedMeanwhile(meanwhile.now());
                        case TaskChange.Gone ignored -> gone(input.draft().name());
                    }));
        }
    }

    public static final class Delete extends ScheduleAction<TaskInput, Void> {

        private final TaskRules rules;

        public Delete(ScheduleService schedule, TaskRules rules, TaskScheduler scheduler) {
            super(DELETE, schedule, scheduler);
            this.rules = rules;
        }

        @Override
        protected CompletableFuture<ActionResult<Void>> onMainThread(ActionContext context, TaskInput input) {
            Optional<TaskView> task = schedule.task(input.id());
            if (task.isEmpty()) {
                return unknown(input.id());
            }
            Optional<ValidationError> refusal = rules.checkServer(task.get().task().server(), context.actor()::hasPermission);
            if (refusal.isPresent()) {
                return refused(refusal.get());
            }
            ScheduledTask before = task.get().task();
            return schedule.delete(input.id()).thenApply(done -> new ActionResult.Success<>(
                    null, Map.of(BEFORE, before), MessageKey.of("schedule.done.deleted"), List.of(before.name())));
        }
    }

    /** Switches a task on or off - registered once for each, so the audit log and permissions can tell them apart. */
    public static final class Toggle extends ScheduleAction<TaskInput, ScheduledTask> {

        private final boolean on;
        private final TaskRules rules;

        public Toggle(boolean on, ScheduleService schedule, TaskRules rules, TaskScheduler scheduler) {
            super(on ? ENABLE : DISABLE, schedule, scheduler);
            this.on = on;
            this.rules = rules;
        }

        @Override
        protected CompletableFuture<ActionResult<ScheduledTask>> onMainThread(ActionContext context, TaskInput input) {
            Optional<TaskView> found = schedule.task(input.id());
            if (found.isEmpty()) {
                return unknown(input.id());
            }
            ScheduledTask stored = found.get().task();
            // Switching off takes no right to what the task does; switching on is as much as creating it.
            Optional<ValidationError> refusal = !on ? rules.checkServer(stored.server(), context.actor()::hasPermission)
                    : rules.checkUse(stored.kind(), stored.options(), stored.server(), context.actor()::hasPermission)
                            .or(() -> rules.kind(stored.kind()).flatMap(kind -> rules.checkStart(stored.plan(), kind, stored.server(),
                                    schedule.now(), schedule.zone(), schedule.quietUntil())));
            if (refusal.isPresent()) {
                return refused(refusal.get());
            }
            return schedule.setEnabled(input.id(), on).thenApply(change -> switch (change) {
                case TaskChange.Saved done -> ActionResult.success(done.task(),
                        MessageKey.of(on ? "schedule.done.enabled" : "schedule.done.disabled"), done.task().name());
                case TaskChange.ChangedMeanwhile meanwhile -> changedMeanwhile(meanwhile.now());
                case TaskChange.Gone ignored -> gone(input.name());
            });
        }
    }

    /** One run - planned ones as the plugin itself, others as whoever pressed "run now". */
    public static final class Run extends ScheduleAction<RunInput, TaskOutcome> {

        private final TaskRules rules;

        public Run(ScheduleService schedule, TaskRules rules, TaskScheduler scheduler) {
            super(RUN, schedule, scheduler);
            this.rules = rules;
        }

        @Override
        protected CompletableFuture<ActionResult<TaskOutcome>> onMainThread(ActionContext context, RunInput input) {
            Optional<TaskView> found = schedule.task(input.id());
            if (found.isEmpty()) {
                return unknown(input.id());
            }
            if (input.remaining() == null) {
                ScheduledTask task = found.get().task();
                Optional<ValidationError> refusal = !found.get().here()
                        ? Optional.of(ValidationError.of(ActionResult.FailureReason.CONFLICT,
                                MessageKey.of("schedule.error.other-server"), task.server()))
                        : rules.checkUse(task.kind(), task.options(), task.server(), context.actor()::hasPermission);
                if (refusal.isPresent()) {
                    return refused(refusal.get());
                }
            }
            return schedule.run(input.id(), input.remaining()).thenApply(outcome -> outcome.status() == TaskOutcome.Status.FAILED
                    ? ActionResult.failure(ActionResult.FailureReason.CONFLICT, outcome.key(), outcome.args().toArray())
                    : ActionResult.success(outcome, outcome.key(), outcome.args().toArray()));
        }
    }

    public static final class Skip extends ScheduleAction<SkipInput, Instant> {

        private final TaskRules rules;
        private final ScheduleTexts texts;

        public Skip(ScheduleService schedule, TaskRules rules, ScheduleTexts texts, TaskScheduler scheduler) {
            super(SKIP, schedule, scheduler);
            this.rules = rules;
            this.texts = texts;
        }

        @Override
        protected CompletableFuture<ActionResult<Instant>> onMainThread(ActionContext context, SkipInput input) {
            Optional<TaskView> task = schedule.task(input.id());
            if (task.isEmpty()) {
                return unknown(input.id());
            }
            Optional<ValidationError> refusal = rules.checkServer(task.get().task().server(), context.actor()::hasPermission)
                    .or(() -> outdated(task.get(), input.run(), schedule, texts));
            if (refusal.isPresent()) {
                return refused(refusal.get());
            }
            return CompletableFuture.completedFuture(schedule.skip(input.id(), context.actor().displayName())
                    .map(left -> skipped(task.get().task(), left))
                    .orElseGet(() -> notMoved(task.get())));
        }

        /** Together with what comes instead, so that a second click on "skip" is no surprise. */
        private ActionResult<Instant> skipped(ScheduledTask task, Instant left) {
            String time = texts.moment(left, schedule.now(), schedule.zone());
            Instant next = schedule.task(task.id()).map(TaskView::next).orElse(null);
            return next == null ? ActionResult.success(left, MessageKey.of("schedule.done.skipped-last"), task.name(), time)
                    : ActionResult.success(left, MessageKey.of("schedule.done.skipped"), task.name(), time,
                            texts.moment(next, schedule.now(), schedule.zone()));
        }
    }

    public static final class Postpone extends ScheduleAction<PostponeInput, Instant> {

        private final TaskRules rules;
        private final ScheduleTexts texts;

        public Postpone(ScheduleService schedule, TaskRules rules, ScheduleTexts texts, TaskScheduler scheduler) {
            super(POSTPONE, schedule, scheduler);
            this.rules = rules;
            this.texts = texts;
        }

        @Override
        protected CompletableFuture<ActionResult<Instant>> onMainThread(ActionContext context, PostponeInput input) {
            Optional<TaskView> task = schedule.task(input.id());
            if (task.isEmpty()) {
                return unknown(input.id());
            }
            // The restart of 04:00 at 20:00 is another restart: as much as planning it.
            Optional<ValidationError> refusal = task.get().kind() == null
                    ? rules.checkServer(task.get().task().server(), context.actor()::hasPermission)
                    : rules.checkPermissions(task.get().kind(), task.get().task().options(), task.get().task().server(),
                            context.actor()::hasPermission);
            refusal = refusal.or(() -> outdated(task.get(), input.run(), schedule, texts));
            if (refusal.isPresent()) {
                return refused(refusal.get());
            }
            return CompletableFuture.completedFuture(schedule.postpone(input.id(), input.by(), context.actor().displayName())
                    .map(until -> ActionResult.success(until, MessageKey.of("schedule.done.postponed"), task.get().task().name(),
                            texts.moment(until, schedule.now(), schedule.zone())))
                    .orElseGet(() -> notMoved(task.get())));
        }
    }

    /** Why a run somebody saw cannot be skipped or moved any more: a colleague was faster, or it is over. */
    private static Optional<ValidationError> outdated(TaskView task, Instant run, ScheduleService schedule, ScheduleTexts texts) {
        if (run == null || task.isNextRun(run)) {
            return Optional.empty();
        }
        String name = task.task().name();
        return Optional.of(schedule.settled(task.task().id(), run)
                .map(settled -> settled.movedTo() == null
                        ? ValidationError.of(ActionResult.FailureReason.CONFLICT, MessageKey.of("schedule.error.already-skipped"),
                                name, settled.by())
                        : ValidationError.of(ActionResult.FailureReason.CONFLICT, MessageKey.of("schedule.error.already-postponed"),
                                name, settled.by(), texts.moment(settled.movedTo(), schedule.now(), schedule.zone())))
                .orElseGet(() -> ValidationError.of(ActionResult.FailureReason.CONFLICT, MessageKey.of("schedule.error.run-over"), name)));
    }

    /** Why the next run could not be skipped or moved: there is none, or it is further away than that is possible. */
    private static <R> ActionResult<R> notMoved(TaskView task) {
        boolean tooFar = task.next() != null || task.countingDown();
        return ActionResult.failure(ActionResult.FailureReason.CONFLICT,
                MessageKey.of(tooFar ? "schedule.error.too-far-ahead" : "schedule.error.nothing-planned"),
                task.task().name(), String.valueOf(ScheduleService.DAYS_AHEAD));
    }
}
