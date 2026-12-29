package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.ScopeKeys;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps the tasks in memory, knows when each is due next on this server and
 * begins it then. Once a second {@link #tick()} compares the clock with
 * those times; nothing is counted in ticks, so neither a slow server nor a
 * changed clock moves a run - see
 * docs/architecture/decisions/0032-schedule.md.
 *
 * <p>Everything here runs on the main thread, except the database calls;
 * their results come back to it. The planned time of a run is stored before
 * the run begins, so a restart in the middle of a countdown does not lead to
 * a second one.
 *
 * <p>What {@link #skip} and {@link #postpone} answer is what happens: after
 * them no run is earlier than they said, however often and in which order
 * they are used.
 */
public final class ScheduleService {

    /** Tells the other servers of a network to read the tasks again. */
    public static final String NETWORK_TOPIC = "core.schedule";

    /** A run this late (the server was frozen, the clock jumped) is left out instead of made up for. */
    static final Duration LATE = Duration.ofSeconds(60);
    /** A one-time run may be a few minutes late - also when the server was down at its time, unless it stops the server. */
    static final Duration LATE_ONCE = Duration.ofMinutes(5);
    /** A server that has only just started is not stopped or restarted by a plan. */
    static final Duration QUIET_AFTER_START = Duration.ofMinutes(5);
    /** How many days ahead staff can skip or postpone. */
    public static final long DAYS_AHEAD = PlanCalculator.MOVED_AHEAD.toDays();
    /** A countdown that begins too late for its warnings is still at least this long. */
    static final Duration SHORTEST_COUNTDOWN = Duration.ofSeconds(10);
    /** A task that keeps failing for the same reason tells staff again after an hour, give or take a late run. */
    static final Duration SAME_FAILURE = Duration.ofMinutes(55);
    private static final Duration CLOCK_SET_BACK = Duration.ofSeconds(1);
    private static final Duration SAME_DAY = Duration.ofDays(1);
    private static final int ASK_AGAIN = 60;
    private static final MessageKey CHANGED = MessageKey.of("schedule.result.changed");
    /** A countdown that has not said it is over this long after its moment never will. */
    private static final Duration COUNTDOWN_OVERDUE = Duration.ofMinutes(5);
    /** The same for a run without a countdown: a backup may take hours. */
    private static final Duration LONGEST_RUN = Duration.ofDays(1);

    /** How far apart two times of the same run can be. */
    private static final Duration SAME_RUN = Duration.ofSeconds(30);
    private static final int SETTLED_KEPT = 10;

    /**
     * A run staff called off or moved, for whoever clicks on the same button after them.
     *
     * @param run     when it should have been
     * @param movedTo when it is instead, or {@code null} if it was called off
     */
    public record Settled(Instant run, Instant movedTo, String by) {
    }

    /** Begins a planned run - as an audited action or, for frequent announcements, without an audit entry. */
    @FunctionalInterface
    public interface PlannedRun {
        CompletableFuture<?> begin(ScheduledTask task, Duration remaining);
    }

    private final ScheduleRepository repository;
    private final Kinds kinds;
    private final TaskHost host;
    private final NetworkService network;
    private final TaskScheduler scheduler;
    private final Clock clock;
    private final Supplier<ZoneId> zone;
    private final Logger logger;

    private final Map<Long, Entry> entries = new LinkedHashMap<>();
    private PlannedRun plannedRun = (task, remaining) -> run(task.id(), remaining);
    private boolean loaded;
    private String loadedKey;
    private ZoneId usedZone;
    private Instant lastTick;
    private Instant startedAt;
    /** Seconds until the tasks are read again under the new name of this server, should the database not answer. */
    private int askAgain;
    /** Counts local changes: a list read from the database before one of them is out of date. */
    private int changes;
    private CompletableFuture<Void> stateWrites = CompletableFuture.completedFuture(null);

    private static final class Entry {
        private ScheduledTask task;
        private TaskState state;
        /** What does it, or {@code null} while nobody offers that kind of task. */
        private TaskKind kind;
        private Duration lead = Duration.ZERO;
        private Instant next;
        /** What is going on right now, or {@code null}. */
        private Run run;
        /** The state before the planned run whose countdown is going on, to plan it again if the task is changed. */
        private TaskState beforeRun;
        /** More than 0 while it is being switched off or deleted: nothing begins any more, however long the database takes. */
        private int held;
        /** Changes are stored one after the other, each on top of the one before. */
        private CompletableFuture<?> changing = CompletableFuture.completedFuture(null);
        /** The failure staff was told about last, and when. */
        private MessageKey toldFailure;
        private Instant toldAt;
        /** What staff did with the last runs, the newest first. After a restart nobody clicks on a button from before. */
        private final Deque<Settled> settled = new ArrayDeque<>();

        private Entry(ScheduledTask task, TaskState state) {
            this.task = task;
            this.state = state;
        }

        private String plan() {
            return task.plan().encode();
        }

        private boolean countingDown() {
            return run != null && run.countdown != null;
        }

        private Instant dueAt() {
            return countingDown() ? run.due : null;
        }

        private void settled(Instant run, Instant movedTo, String by) {
            settled.addFirst(new Settled(run, movedTo, by));
            if (settled.size() > SETTLED_KEPT) {
                settled.removeLast();
            }
        }
    }

    public ScheduleService(ScheduleRepository repository, Kinds kinds, TaskHost host, NetworkService network, TaskScheduler scheduler,
            Clock clock, Supplier<ZoneId> zone, Logger logger) {
        this.repository = repository;
        this.kinds = kinds;
        this.host = host;
        this.network = network;
        this.scheduler = scheduler;
        this.clock = clock;
        this.zone = zone;
        this.logger = logger;
        this.startedAt = clock.instant();
    }

    /** How planned runs begin, set once while the module starts - the action needs this service, and the service the action. */
    public void plannedRun(PlannedRun begin) {
        this.plannedRun = begin;
    }

    // --- Reading --------------------------------------------------------------

    /** Whether the tasks were read from the database yet. */
    public boolean loaded() {
        return loaded;
    }

    public Instant now() {
        return clock.instant();
    }

    public ZoneId zone() {
        return zone.get();
    }

    /** Until then no task stops or restarts this server: it has only just started. */
    public Instant quietUntil() {
        return startedAt.plus(QUIET_AFTER_START);
    }

    /** Every task: the next one due first, those without a next run last. */
    public List<TaskView> tasks() {
        List<TaskView> views = new ArrayList<>(entries.values().stream().map(this::view).toList());
        views.sort((a, b) -> {
            Instant first = a.dueAt() != null ? a.dueAt() : a.next();
            Instant second = b.dueAt() != null ? b.dueAt() : b.next();
            int byTime = first == null ? (second == null ? 0 : 1) : second == null ? -1 : first.compareTo(second);
            return byTime != 0 ? byTime : a.task().name().compareToIgnoreCase(b.task().name());
        });
        return views;
    }

    public Optional<TaskView> task(long id) {
        return Optional.ofNullable(entries.get(id)).map(this::view);
    }

    /** By id ({@code 3} or {@code #3}), one-word name ({@code nightly-restart}) or full name. */
    public Optional<TaskView> find(String reference) {
        String raw = reference.trim();
        String slug = ScheduledTask.slug(raw);
        Optional<Entry> byName = entries.values().stream().filter(entry -> entry.task.slug().equals(slug)).findFirst();
        if (byName.isPresent() && !raw.startsWith("#")) {
            return byName.map(this::view);
        }
        try {
            return task(Long.parseLong(raw.startsWith("#") ? raw.substring(1) : raw));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Whether another task than {@code exceptId} already has this name - commands could not tell them apart. */
    public boolean nameTaken(String name, long exceptId) {
        String slug = ScheduledTask.slug(name);
        return entries.values().stream().anyMatch(entry -> entry.task.id() != exceptId && entry.task.slug().equals(slug));
    }

    private TaskView view(Entry entry) {
        boolean here = entry.task.runsOn(network.serverName());
        return new TaskView(entry.task, entry.kind, entry.state, here, entry.next,
                entry.next != null && entry.next.equals(entry.state.deferredUntil()), entry.dueAt(),
                entry.run != null && !entry.countingDown(), entry.lead);
    }

    // --- Changing -------------------------------------------------------------

    public CompletableFuture<ScheduledTask> create(TaskDraft draft, String createdBy) {
        Instant now = clock.instant();
        ScheduledTask task = new ScheduledTask(0, draft.name(), draft.server(), true, draft.plan(), draft.kind(), draft.options(), createdBy, now, now);
        changes++;
        return onMain(repository.save(task), stored -> {
            put(stored);
            tellNetwork();
            return stored;
        });
    }

    /**
     * Changes a task. A countdown for its old settings is called off; the run
     * it belonged to is still due and gets a new one by the new settings.
     *
     * @param shown what whoever changes it had in front of them. If it is something else by now, nothing is saved: it
     *              would take back what somebody else has just changed
     */
    public CompletableFuture<TaskChange> edit(long id, TaskDraft shown, TaskDraft draft) {
        Entry entry = entries.get(id);
        return entry == null ? CompletableFuture.completedFuture(new TaskChange.Gone())
                : change(entry, shown, task -> task.with(draft, clock.instant()));
    }

    /**
     * Switches a task on or off. Off, a countdown stops at once and not only
     * when the database has answered. Whatever a task has become can be
     * switched off, but only what is known here can be switched on.
     */
    public CompletableFuture<TaskChange> setEnabled(long id, boolean on) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return CompletableFuture.completedFuture(new TaskChange.Gone());
        }
        UnaryOperator<ScheduledTask> change = task -> task.withEnabled(on, clock.instant());
        return on ? change(entry, TaskDraft.of(entry.task), change) : holding(entry, () -> change(entry, null, change));
    }

    /** Deletes a task, on every server. Like switching it off, this stops a countdown at once. */
    public CompletableFuture<Void> delete(long id) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return CompletableFuture.completedFuture(null);
        }
        return holding(entry, () -> afterOthers(entry, () -> {
            changes++;
            return onMain(repository.deleteById(id), done -> {
                remove(id);
                tellNetwork();
                return null;
            });
        }));
    }

    /** @param shown what {@code change} was meant for; {@code null} if it is right for whatever the task is by now */
    private CompletableFuture<TaskChange> change(Entry entry, TaskDraft shown, UnaryOperator<ScheduledTask> change) {
        return afterOthers(entry, () -> write(entry, shown, change));
    }

    private CompletableFuture<TaskChange> write(Entry entry, TaskDraft shown, UnaryOperator<ScheduledTask> change) {
        ScheduledTask before = entry.task;
        if (entries.get(before.id()) != entry) {
            return CompletableFuture.completedFuture(new TaskChange.Gone());
        }
        if (shown != null && !shown.equals(TaskDraft.of(before))) {
            return CompletableFuture.completedFuture(new TaskChange.ChangedMeanwhile(before));
        }
        ScheduledTask changed = change.apply(before);
        changes++;
        return onMain(repository.update(changed, before.updatedAt()), saved -> {
            if (!saved) {
                return writeToNewer(entry, shown, change);
            }
            put(changed);
            tellNetwork();
            return CompletableFuture.<TaskChange>completedFuture(new TaskChange.Saved(before, changed));
        }).thenCompose(Function.identity());
    }

    /** Another server changed the task, and its message is not here yet - or there is none, without network mode. */
    private CompletableFuture<TaskChange> writeToNewer(Entry entry, TaskDraft shown, UnaryOperator<ScheduledTask> change) {
        long id = entry.task.id();
        return onMain(repository.findById(id), newer -> {
            if (newer.isEmpty()) {
                remove(id);
                return CompletableFuture.<TaskChange>completedFuture(new TaskChange.Gone());
            }
            if (entries.get(id) == entry) {
                put(newer.get());
            }
            return write(entry, shown, change);
        }).thenCompose(Function.identity());
    }

    /** Two changes of one task at the same time: the second one is made to what the first one left. */
    private static <T> CompletableFuture<T> afterOthers(Entry entry, Supplier<CompletableFuture<T>> change) {
        CompletableFuture<T> result = entry.changing.handle((done, error) -> null).thenCompose(ignored -> change.get());
        entry.changing = result;
        return result;
    }

    /**
     * Stops the task before {@code change} is stored. If that fails, it goes
     * on with its next run - the one staff just stopped stays stopped.
     */
    private <T> CompletableFuture<T> holding(Entry entry, Supplier<CompletableFuture<T>> change) {
        TaskState beforeRun = entry.beforeRun;
        if (entry.countingDown()) {
            callOff(entry, null);
            finished(entry, TaskOutcome.skipped(CHANGED));
            entry.beforeRun = beforeRun;
        }
        entry.held++;
        return change.get().whenComplete((done, error) -> {
            entry.held--;
            entry.beforeRun = null;
        });
    }

    private void put(ScheduledTask task) {
        changes++;
        Entry entry = entries.computeIfAbsent(task.id(), id -> new Entry(task, TaskState.fresh(id, serverKey())));
        ScheduledTask before = entry.task;
        TaskState stateBefore = entry.state;
        Instant now = clock.instant();
        entry.task = task;
        boolean stopped = !task.enabled() || !task.runsOn(network.serverName());
        boolean other = !before.plan().equals(task.plan()) || !before.kind().equals(task.kind()) || !before.options().equals(task.options());
        if (entry.beforeRun != null && (stopped || other)) {
            // Tonight's run did not take place yet. By the new settings it may still be due tonight.
            entry.state = entry.state.plannedAs(entry.beforeRun);
        }
        plan(entry, now);
        if (entry.countingDown() && (stopped || other)) {
            callOff(entry, stopped || entry.beforeRun == null ? null : entry.next);
            entry.state = entry.state.withOutcome(TaskOutcome.skipped(CHANGED));
        }
        if (stopped || other) {
            entry.beforeRun = null;
            entry.toldFailure = null; // whoever repairs a task wants to know if it fails again
        }
        if (!entry.state.equals(stateBefore)) {
            store(entry);
        }
    }

    private void remove(long id) {
        changes++;
        Entry entry = entries.remove(id);
        if (entry != null) {
            callOff(entry, null);
        }
    }

    // --- Skipping and postponing ------------------------------------------------

    /**
     * Leaves out the next run on this server - or calls off the one whose
     * countdown is running. The one after it is later than that, always.
     *
     * @return the time that is left out; empty if nothing is planned, or if so many runs are skipped already that the
     *         next one is further away than staff can skip ({@link PlanCalculator#MOVED_AHEAD})
     */
    public Optional<Instant> skip(long id, String by) {
        Entry entry = entries.get(id);
        if (entry == null || (!entry.countingDown() && entry.next == null)) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Instant left = entry.dueAt();
        if (left != null) {
            callOff(entry, null);
            entry.state = entry.state.withOutcome(TaskOutcome.skipped(MessageKey.of("schedule.result.called-off"), by));
        } else {
            left = entry.next;
            if (left.isAfter(PlanCalculator.furthest(entry.task.plan(), now, zone.get()))) {
                return Optional.empty();
            }
            entry.state = entry.state.skipped(entry.plan(), left);
        }
        entry.settled(left, null, by);
        plan(entry, now);
        settleOverlapped(entry, now);
        store(entry);
        return Optional.of(left);
    }

    /**
     * Moves the next run on this server, or the one whose countdown is
     * running; the warnings start again before the new time. Runs planned in
     * between are left out.
     *
     * @return the new time; empty if nothing is planned, or if it is too far away ({@link PlanCalculator#furthest})
     */
    public Optional<Instant> postpone(long id, Duration duration, String by) {
        Entry entry = entries.get(id);
        if (entry == null || (!entry.countingDown() && entry.next == null)) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Instant from = entry.countingDown() ? entry.dueAt() : entry.next;
        Instant until = (from.isAfter(now) ? from : now).plus(duration);
        if (until.isAfter(PlanCalculator.furthest(entry.task.plan(), now, zone.get()))) {
            return Optional.empty();
        }
        if (entry.countingDown()) {
            entry.state = entry.state.withOutcome(TaskOutcome.skipped(MessageKey.of("schedule.result.postponed"), by));
        }
        callOff(entry, until);
        entry.state = entry.state.deferred(entry.plan(), until);
        entry.settled(from, until, by);
        plan(entry, now);
        store(entry);
        return Optional.of(until);
    }

    /** What staff already did with that run on this server, if it was not long ago. */
    public Optional<Settled> settled(long id, Instant run) {
        Entry entry = entries.get(id);
        return entry == null ? Optional.empty() : entry.settled.stream().filter(settled -> sameRun(settled.run(), run)).findFirst();
    }

    static boolean sameRun(Instant one, Instant other) {
        return Duration.between(one, other).abs().compareTo(SAME_RUN) < 0;
    }

    /** @param movedTo when it happens instead, or {@code null} */
    private void callOff(Entry entry, Instant movedTo) {
        TaskRun.Countdown countdown = entry.countingDown() ? entry.run.countdown : null;
        if (countdown == null) {
            return;
        }
        entry.run = null;
        entry.beforeRun = null;
        // A time of day says nothing about a run in a week.
        LocalTime time = movedTo == null || movedTo.isAfter(clock.instant().plus(SAME_DAY)) ? null : time(movedTo);
        try {
            LocaleScope.run(null, () -> countdown.cancel(time));
        } catch (Throwable e) {
            // It may belong to an extension that is gone already.
            logger.log(Level.WARNING, e, () -> described(entry) + " failed to call off its countdown");
        }
    }

    // --- Running ----------------------------------------------------------------

    /** Once a second: begins what is due. */
    public void tick() {
        if (!loaded) {
            return;
        }
        Instant now = clock.instant();
        boolean setBack = lastTick != null && now.isBefore(lastTick.minus(CLOCK_SET_BACK));
        lastTick = now;
        if (startedAt.isAfter(now)) {
            startedAt = now;
        }
        ZoneId currentZone = zone.get();
        if (setBack || !currentZone.equals(usedZone)) {
            usedZone = currentZone;
            entries.values().forEach(entry -> plan(entry, now));
        }
        if (!serverKey().equals(loadedKey) && --askAgain <= 0) {
            askAgain = ASK_AGAIN;
            onNetworkChange(); // the proxy just told this server its name
        }
        for (Entry entry : List.copyOf(entries.values())) {
            try {
                tick(entry, now);
            } catch (Throwable e) {
                // One broken task must not stop the others.
                logger.log(Level.SEVERE, e, () -> described(entry) + " failed");
                TaskOutcome failed = TaskOutcome.failed(MessageKey.of("schedule.result.error"));
                entry.state = entry.state.withOutcome(failed, now);
                store(entry);
                tellIfFailed(entry, failed);
                plan(entry, now);
            }
        }
    }

    private void tick(Entry entry, Instant now) {
        if (entry.kind != kinds.get(entry.task.kind()).orElse(null)) {
            kindChanged(entry, now);
        }
        if (entry.run != null && --entry.run.patience <= 0) {
            giveUp(entry, now);
        }
        Instant planned = entry.next;
        if (planned == null || entry.held > 0 || entry.countingDown() || now.isBefore(planned.minus(entry.lead))) {
            return;
        }
        if (Duration.between(planned, now).compareTo(allowedDelay(entry)) > 0) {
            plan(entry, now);
            noteMissed(entry);
            return;
        }
        if (entry.run != null) {
            // The last run is not done yet; two at a time is nothing a kind has to cope with.
            entry.state = entry.state.settled(entry.plan(), planned);
            plan(entry, now);
            leftOut(entry, TaskOutcome.skipped(MessageKey.of("schedule.result.still-running")));
            return;
        }
        TaskState before = entry.state;
        entry.state = entry.state.begun(entry.plan(), planned, now);
        plan(entry, now);
        Optional<TaskOutcome> skip = entry.kind.skip(entry.task.options());
        if (skip.isPresent()) {
            leftOut(entry, skip.get());
            return;
        }
        entry.beforeRun = before;
        store(entry);
        Duration left = Duration.between(now, planned);
        Duration shortest = entry.lead.compareTo(SHORTEST_COUNTDOWN) < 0 ? entry.lead : SHORTEST_COUNTDOWN;
        plannedRun.begin(entry.task, left.compareTo(shortest) < 0 ? shortest : left).exceptionally(error -> {
            logger.log(Level.SEVERE, error, () -> described(entry) + " failed");
            return null;
        });
    }

    /** Stored only if it is news: a message every minute while nobody is online is nothing to write down each time. */
    private void leftOut(Entry entry, TaskOutcome why) {
        boolean news = !why.equals(entry.state.outcome());
        entry.state = entry.state.leftOut(why, clock.instant());
        if (news) {
            store(entry);
        }
    }

    /** For the log: with the extension that has to be repaired or updated. */
    private static String described(Entry entry) {
        return "The scheduled task \"" + entry.task.name() + "\" (" + Kinds.describe(entry.task.kind(), entry.kind) + ")";
    }

    /** What does it was switched off or on, or an extension was reloaded: the old one is not asked any more. */
    private void kindChanged(Entry entry, Instant now) {
        if (entry.run != null) {
            if (entry.beforeRun != null && entry.countingDown()) {
                // Reloaded in the middle of the countdown, the new one goes on with it.
                entry.state = entry.state.plannedAs(entry.beforeRun);
            }
            callOff(entry, null);
            entry.run = null;
            finished(entry, TaskOutcome.skipped(MessageKey.of("schedule.result.kind-gone")));
        }
        plan(entry, now);
        noteMissed(entry);
    }

    /** It never said how it went - and nothing else runs until it does. */
    private void giveUp(Entry entry, Instant now) {
        logger.warning(() -> described(entry) + " never said how its last run went.");
        ended(entry, TaskOutcome.failed(MessageKey.of("schedule.result.no-answer")), now);
    }

    /**
     * Runs a task now.
     *
     * @param remaining until the planned moment, or {@code null} for a run by hand: its countdown has the full length
     */
    public CompletableFuture<TaskOutcome> run(long id, Duration remaining) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return CompletableFuture.completedFuture(TaskOutcome.failed(MessageKey.of("schedule.error.unknown"), String.valueOf(id)));
        }
        if (entry.run != null) {
            return CompletableFuture.completedFuture(TaskOutcome.failed(
                    MessageKey.of(entry.countingDown() ? "schedule.error.already-running" : "schedule.error.still-running"), entry.task.name()));
        }
        if (entry.kind == null) {
            return CompletableFuture.completedFuture(TaskOutcome.failed(MessageKey.of("schedule.error.kind-unknown"), entry.task.kind()));
        }
        if (remaining != null && (entry.held > 0 || entry.beforeRun == null)) {
            // Switched off or changed in the moment between being due and beginning; if it is still due, tick() begins it again.
            return CompletableFuture.completedFuture(TaskOutcome.skipped(CHANGED));
        }
        Instant now = clock.instant();
        boolean byHand = remaining == null;
        if (byHand) {
            entry.beforeRun = null;
            entry.state = entry.state.begunByHand(now);
        }
        Optional<MessageKey> unavailable = entry.kind.unavailable();
        if (unavailable.isPresent()) {
            return notStarted(entry, TaskOutcome.failed(unavailable.get()), byHand);
        }
        Duration left = byHand ? entry.lead : remaining;
        Run run = new Run(entry, left, now.plus(left), !byHand);
        entry.run = run;
        TaskRun started;
        try {
            // What everyone reads is in the server's language, not in that of the staff member who clicked "Run now".
            started = LocaleScope.call(null, () -> entry.kind.start(run));
        } catch (Throwable e) {
            logger.log(Level.SEVERE, e, () -> described(entry) + " failed");
            return notStarted(entry, TaskOutcome.failed(MessageKey.of("schedule.result.error")), byHand);
        }
        run.started(started.countdown());
        return onMain(started.outcome().handle((answer, error) -> {
            if (answer != null) {
                return answer;
            }
            logger.log(Level.SEVERE, error, () -> described(entry) + " failed"
                    + (error == null ? ": it has no outcome" : ""));
            return TaskOutcome.failed(MessageKey.of("schedule.result.error"));
        }), outcome -> {
            if (entry.run == run) { // otherwise it is over already, and how that went is recorded
                if (run.countdown == null) {
                    entry.run = null;
                }
                finished(entry, outcome, byHand);
            }
            return outcome;
        });
    }

    private CompletableFuture<TaskOutcome> notStarted(Entry entry, TaskOutcome why, boolean byHand) {
        entry.run = null;
        entry.beforeRun = null;
        finished(entry, why, byHand);
        return CompletableFuture.completedFuture(why);
    }

    /** One run as its kind sees it. */
    private final class Run implements TaskStart {

        private final Entry entry;
        private final ScheduledTask task;
        private final Duration remaining;
        private final Instant due;
        private final boolean planned;
        private volatile int memory;
        private TaskRun.Countdown countdown;
        private boolean started;
        /** Told before {@link TaskKind#start} even returned. */
        private TaskOutcome early;
        /** Seconds until it is given up. Counted, not compared with the clock: a clock that is set must not end a countdown. */
        private long patience = LONGEST_RUN.toSeconds();

        private Run(Entry entry, Duration remaining, Instant due, boolean planned) {
            this.entry = entry;
            this.task = entry.task;
            this.remaining = remaining;
            this.due = due;
            this.planned = planned;
            this.memory = entry.state.memory();
        }

        private void started(TaskRun.Countdown begun) {
            started = true;
            countdown = begun;
            if (begun == null) {
                entry.beforeRun = null;
                return;
            }
            patience = remaining.plus(COUNTDOWN_OVERDUE).toSeconds();
            if (early != null) {
                ended(entry, early, clock.instant());
            }
        }

        @Override
        public String taskName() {
            return task.name();
        }

        @Override
        public TaskOptions options() {
            return task.options();
        }

        @Override
        public Duration remaining() {
            return remaining;
        }

        @Override
        public LocalTime at() {
            return time(due);
        }

        @Override
        public boolean planned() {
            return planned;
        }

        @Override
        public <I, R> CompletableFuture<ActionResult<R>> run(ActionId action, I input) {
            return host.run(action, input);
        }

        @Override
        public int memory() {
            return memory;
        }

        @Override
        public void remember(int value) {
            memory = value;
            scheduler.runOnMainThread(() -> {
                entry.state = entry.state.remembering(value);
                if (entry.run != this) {
                    store(entry); // after its end, which stores everything else
                }
            });
        }

        @Override
        public void tellStaff(Duration left) {
            scheduler.runOnMainThread(() -> host.tellStaff(task, due, at(), left));
        }

        @Override
        public void update(TaskOutcome outcome) {
            Objects.requireNonNull(outcome, "outcome");
            scheduler.runOnMainThread(() -> {
                if (entry.run == this && countdown != null) {
                    entry.state = entry.state.withOutcome(outcome);
                    store(entry);
                }
            });
        }

        @Override
        public void finished(TaskOutcome outcome) {
            Objects.requireNonNull(outcome, "outcome");
            scheduler.runOnMainThread(() -> {
                if (entry.run != this) {
                    return; // called off here already: that outcome is recorded where it was called off
                }
                if (!started) {
                    early = outcome;
                } else if (countdown != null) {
                    ended(entry, outcome, clock.instant());
                }
            });
        }
    }

    /** What was going on is over. */
    private void ended(Entry entry, TaskOutcome outcome, Instant now) {
        entry.run = null;
        entry.beforeRun = null;
        settleOverlapped(entry, now);
        finished(entry, outcome);
    }

    /**
     * After a countdown by hand: the planned run whose own countdown should
     * have begun in the meantime was this one. Otherwise it would begin a
     * second after staff called this one off.
     */
    private void settleOverlapped(Entry entry, Instant now) {
        if (entry.next != null && entry.lead.isPositive() && now.isAfter(entry.next.minus(entry.lead))) {
            entry.state = entry.state.settled(entry.plan(), entry.next);
            plan(entry, now);
        }
    }

    private LocalTime time(Instant instant) {
        return instant.atZone(zone.get()).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
    }

    private void finished(Entry entry, TaskOutcome outcome) {
        finished(entry, outcome, false);
    }

    /** @param answered whether somebody waits for the outcome and gets it as the answer to their click */
    private void finished(Entry entry, TaskOutcome outcome, boolean answered) {
        entry.state = entry.state.withOutcome(outcome);
        store(entry);
        if (!answered) {
            tellIfFailed(entry, outcome);
        }
    }

    private void tellIfFailed(Entry entry, TaskOutcome outcome) {
        if (outcome.status() != TaskOutcome.Status.FAILED) {
            return;
        }
        Instant now = clock.instant();
        // Every minute the same message helps nobody.
        if (outcome.key().equals(entry.toldFailure) && Duration.between(entry.toldAt, now).abs().compareTo(SAME_FAILURE) < 0) {
            return;
        }
        entry.toldFailure = outcome.key();
        entry.toldAt = now;
        ScheduledTask task = entry.task;
        scheduler.runOnMainThread(() -> host.tellFailure(task, outcome));
    }

    // --- Planning ---------------------------------------------------------------

    private void plan(Entry entry, Instant now) {
        entry.state = entry.state.under(entry.plan());
        entry.kind = kinds.get(entry.task.kind()).orElse(null);
        entry.lead = lead(entry);
        entry.next = entry.kind != null && entry.task.enabled() && entry.task.runsOn(network.serverName()) ? next(entry, now) : null;
    }

    /** Never as long as the time between two runs, whatever the kind says: each of them would begin before the last one was done. */
    private static Duration lead(Entry entry) {
        if (entry.kind == null) {
            return Duration.ZERO;
        }
        Duration wanted = entry.kind.lead(entry.task.options());
        Duration longest = entry.task.plan().longestLead();
        return wanted.compareTo(longest) < 0 ? wanted : longest;
    }

    private Instant next(Entry entry, Instant now) {
        TaskState state = entry.state;
        SchedulePlan plan = entry.task.plan();
        Instant earliest = now.minus(allowedDelay(entry));
        if (entry.kind.stopsServer() && earliest.isBefore(quietUntil())) {
            earliest = quietUntil();
        }
        Instant moved = state.deferredUntil();
        if (moved != null && !moved.isBefore(earliest) && !moved.isAfter(PlanCalculator.furthest(plan, now, zone.get()))) {
            return moved;
        }
        if (plan instanceof SchedulePlan.Once once) {
            // Done, missed or skipped is done, also if its date is another moment since the time zone was changed.
            boolean settled = state.lastPlanned() != null || state.skipUntil() != null;
            Instant at = PlanCalculator.at(once, zone.get());
            return settled || at.isBefore(earliest) ? null : at;
        }
        Instant after = PlanCalculator.baseline(plan, seenUntil(entry, now), state.lastPlanned(), state.skipUntil());
        return PlanCalculator.next(plan, after.isBefore(earliest) ? earliest : after, zone.get()).orElse(null);
    }

    /**
     * Whatever was due by then has begun. Counted from now instead, a run
     * whose time has just come would be forgotten if the task is planned
     * again before the next tick - and it is every minute in a network.
     */
    private Instant seenUntil(Entry entry, Instant now) {
        Instant seen = lastTick == null || lastTick.isAfter(now) ? now : lastTick;
        Instant created = entry.task.createdAt();
        // 04:00, planned at 04:00:20 on a server that hangs, is tomorrow.
        return !seen.isBefore(created) ? seen : created.isAfter(now) ? now : created;
    }

    /** How late a run may begin because the server was busy, or - only once, only what does not stop it - was not running. */
    private static Duration allowedDelay(Entry entry) {
        return switch (entry.task.plan()) {
            case SchedulePlan.Once once when !entry.kind.stopsServer() -> LATE_ONCE;
            // Late by half an interval, the next run is as close as this one.
            case SchedulePlan.Every every when every.minutes() * 30L < LATE.toSeconds() -> Duration.ofSeconds(every.minutes() * 30L);
            default -> LATE;
        };
    }

    // --- Loading and storing ------------------------------------------------------

    /**
     * Reads the tasks: when the module starts, and in network mode again
     * after a change on another server. What this server did with the tasks
     * it already knows stays as it is in memory - nobody else writes that.
     */
    public CompletableFuture<Void> reload() {
        int before = changes;
        String key = serverKey();
        return repository.findAll().thenCompose(tasks -> repository.findStates(key)
                .thenCompose(states -> onMain(CompletableFuture.completedFuture(tasks), list -> {
                    if (before != changes) {
                        // Someone changed a task in the meantime; the list may be from before that.
                        return reload();
                    }
                    apply(key, list, states);
                    return CompletableFuture.<Void>completedFuture(null);
                }))).thenCompose(inner -> inner);
    }

    private void apply(String key, List<ScheduledTask> tasks, Collection<TaskState> states) {
        Instant now = clock.instant();
        // The proxy tells a new network server its name when the first player joins.
        boolean renamed = !key.equals(loadedKey);
        loadedKey = key;
        askAgain = 0;
        usedZone = zone.get();
        Map<Long, TaskState> stored = new HashMap<>();
        states.forEach(state -> stored.put(state.taskId(), state));
        List<Long> known = tasks.stream().map(ScheduledTask::id).toList();
        List.copyOf(entries.keySet()).stream().filter(id -> !known.contains(id)).forEach(this::remove);
        for (ScheduledTask task : tasks) {
            Entry entry = entries.get(task.id());
            TaskState state = stored.get(task.id());
            boolean unknown = entry == null || renamed;
            if (entry == null) {
                entry = new Entry(task, state == null ? TaskState.fresh(task.id(), key) : state);
                entries.put(task.id(), entry);
            } else if (renamed && state != null && !entry.state.isNewerThan(state)) {
                entry.state = state;
            } else if (renamed) {
                // What ran under the old name was this server, too.
                entry.state = entry.state.on(key);
                store(entry);
            }
            if (!entry.task.equals(task)) {
                put(task);
            }
            plan(entry, now);
            if (unknown) {
                noteMissed(entry);
            }
        }
        loaded = true;
    }

    /**
     * A one-time task whose time passed while the server was down, asleep or
     * had only just started says so instead of "never ran" - and is done with
     * it, whatever the time zone is changed to.
     */
    private void noteMissed(Entry entry) {
        if (entry.kind == null || entry.next != null || entry.run != null || !entry.task.enabled() || !entry.task.runsOn(network.serverName())
                || !(entry.task.plan() instanceof SchedulePlan.Once once)) {
            return;
        }
        boolean settled = entry.state.lastPlanned() != null || entry.state.skipUntil() != null;
        // Moved, and the new time passed as well.
        if (!settled || entry.state.deferredUntil() != null) {
            Instant missed = entry.state.deferredUntil() == null ? PlanCalculator.at(once, zone.get()) : entry.state.deferredUntil();
            entry.state = entry.state.settled(entry.plan(), PlanCalculator.at(once, zone.get()))
                    .withOutcome(TaskOutcome.skipped(MessageKey.of("schedule.result.missed")), missed);
            store(entry);
        }
    }

    /** Another server changed a task, or this one got another name. */
    public void onNetworkChange() {
        reload().exceptionally(error -> {
            logger.log(Level.WARNING, "Could not read the scheduled tasks again after a change in the network", error);
            return null;
        });
    }

    private void tellNetwork() {
        if (network.enabled()) {
            network.publish(NETWORK_TOPIC, Map.of());
        }
    }

    private String serverKey() {
        return ScopeKeys.server(network);
    }

    /** One after the other, so an older state never overwrites a newer one. */
    private void store(Entry entry) {
        TaskState state = entry.state;
        stateWrites = stateWrites.thenCompose(done -> repository.saveState(state)).exceptionally(error -> {
            logger.log(Level.WARNING, error, () -> "Could not store what the scheduled task #" + state.taskId() + " did");
            return null;
        });
    }

    private <T, R> CompletableFuture<R> onMain(CompletableFuture<T> future, Function<T, R> then) {
        CompletableFuture<R> result = new CompletableFuture<>();
        // A failure as well: whoever waits for it goes on with the tasks.
        future.whenComplete((value, error) -> scheduler.runOnMainThread(() -> {
            if (error != null) {
                result.completeExceptionally(error);
                return;
            }
            try {
                result.complete(then.apply(value));
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        }));
        return result;
    }
}
