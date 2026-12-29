package dev.universaladmin.modules.schedule;

import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.ScopeKeys;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 */
public final class ScheduleService {

    /** Tells the other servers of a network to read the tasks again. */
    public static final String NETWORK_TOPIC = "core.schedule";

    /** A run this late (the server was frozen, the clock jumped) is left out instead of made up for. */
    static final Duration LATE = Duration.ofSeconds(60);
    /** A one-time run may be a few minutes late - also when the server was down at its time. */
    static final Duration LATE_ONCE = Duration.ofMinutes(5);
    /** A countdown that begins too late for its warnings is still at least this long. */
    static final Duration SHORTEST_COUNTDOWN = Duration.ofSeconds(10);
    private static final Duration CLOCK_SET_BACK = Duration.ofSeconds(1);

    /** Begins a planned run - as an audited action or, for frequent announcements, without an audit entry. */
    @FunctionalInterface
    public interface PlannedRun {
        CompletableFuture<?> begin(ScheduledTask task, Duration remaining);
    }

    private final ScheduleRepository repository;
    private final TaskOperations operations;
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
    /** Counts local changes: a list read from the database before one of them is out of date. */
    private int changes;
    private CompletableFuture<Void> stateWrites = CompletableFuture.completedFuture(null);

    private static final class Entry {
        private ScheduledTask task;
        private TaskState state;
        private Instant next;
        private TaskOperations.Countdown countdown;
        private Instant dueAt;

        private Entry(ScheduledTask task, TaskState state) {
            this.task = task;
            this.state = state;
        }

        private String plan() {
            return task.plan().encode();
        }
    }

    public ScheduleService(ScheduleRepository repository, TaskOperations operations, NetworkService network, TaskScheduler scheduler,
            Clock clock, Supplier<ZoneId> zone, Logger logger) {
        this.repository = repository;
        this.operations = operations;
        this.network = network;
        this.scheduler = scheduler;
        this.clock = clock;
        this.zone = zone;
        this.logger = logger;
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
        return new TaskView(entry.task, entry.state, here, entry.next,
                entry.next != null && entry.next.equals(entry.state.deferredUntil()), entry.dueAt);
    }

    // --- Changing -------------------------------------------------------------

    public CompletableFuture<ScheduledTask> create(TaskDraft draft, String createdBy) {
        Instant now = clock.instant();
        ScheduledTask task = new ScheduledTask(0, draft.name(), draft.server(), true, draft.plan(), draft.action(), createdBy, now, now);
        changes++;
        return onMain(repository.save(task), stored -> {
            put(stored);
            tellNetwork();
            return stored;
        });
    }

    /** Changes a task. A countdown that is running for its old settings is called off. */
    public CompletableFuture<ScheduledTask> edit(long id, TaskDraft draft) {
        return change(id, task -> task.with(draft, clock.instant()));
    }

    public CompletableFuture<ScheduledTask> setEnabled(long id, boolean on) {
        return change(id, task -> task.withEnabled(on, clock.instant()));
    }

    private CompletableFuture<ScheduledTask> change(long id, UnaryOperator<ScheduledTask> change) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("No scheduled task " + id));
        }
        changes++;
        return onMain(repository.save(change.apply(entry.task)), stored -> {
            put(stored);
            tellNetwork();
            return stored;
        });
    }

    public CompletableFuture<Void> delete(long id) {
        changes++;
        return onMain(repository.deleteById(id), done -> {
            remove(id);
            tellNetwork();
            return null;
        });
    }

    private void put(ScheduledTask task) {
        changes++;
        Entry entry = entries.computeIfAbsent(task.id(), id -> new Entry(task, TaskState.fresh(id, serverKey())));
        ScheduledTask before = entry.task;
        entry.task = task;
        if (!task.enabled() || !task.runsOn(network.serverName())
                || !before.plan().equals(task.plan()) || !before.action().equals(task.action())) {
            callOff(entry, null);
        }
        plan(entry, clock.instant());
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
     * countdown is running.
     *
     * @return the time that is left out; empty if nothing is planned
     */
    public Optional<Instant> skip(long id, String by) {
        Entry entry = entries.get(id);
        if (entry == null || (entry.dueAt == null && entry.next == null)) {
            return Optional.empty();
        }
        Instant left = entry.dueAt;
        if (left != null) {
            callOff(entry, null);
            entry.state = entry.state.withOutcome(RunOutcome.skipped("schedule.result.called-off", by));
        } else {
            left = entry.next;
            entry.state = entry.state.skipped(entry.plan(), left);
        }
        plan(entry, clock.instant());
        store(entry);
        return Optional.of(left);
    }

    /**
     * Moves the next run on this server, or the one whose countdown is
     * running; the warnings start again before the new time.
     *
     * @return the new time; empty if nothing is planned
     */
    public Optional<Instant> postpone(long id, Duration duration, String by) {
        Entry entry = entries.get(id);
        if (entry == null || (entry.dueAt == null && entry.next == null)) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Instant from = entry.dueAt != null ? entry.dueAt : entry.next;
        Instant until = (from.isAfter(now) ? from : now).plus(duration);
        if (entry.dueAt != null) {
            entry.state = entry.state.withOutcome(RunOutcome.skipped("schedule.result.postponed", by));
        }
        callOff(entry, until);
        entry.state = entry.state.deferred(entry.plan(), until);
        plan(entry, now);
        store(entry);
        return Optional.of(until);
    }

    private void callOff(Entry entry, Instant movedTo) {
        TaskOperations.Countdown countdown = entry.countdown;
        entry.countdown = null;
        entry.dueAt = null;
        if (countdown != null) {
            LocaleScope.run(null, () -> countdown.cancel(movedTo));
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
        ZoneId currentZone = zone.get();
        if (setBack || !currentZone.equals(usedZone)) {
            usedZone = currentZone;
            entries.values().forEach(entry -> plan(entry, now));
        }
        for (Entry entry : List.copyOf(entries.values())) {
            try {
                tick(entry, now);
            } catch (RuntimeException e) {
                // One broken task must not stop the others.
                logger.log(Level.SEVERE, e, () -> "The scheduled task \"" + entry.task.name() + "\" failed");
                finished(entry, RunOutcome.failed("schedule.result.error"));
                plan(entry, now);
            }
        }
    }

    private void tick(Entry entry, Instant now) {
        Instant planned = entry.next;
        if (planned == null || entry.countdown != null || now.isBefore(planned.minus(entry.task.action().lead()))) {
            return;
        }
        if (Duration.between(planned, now).compareTo(allowedDelay(entry)) > 0) {
            plan(entry, now);
            return;
        }
        entry.state = entry.state.begun(entry.plan(), planned, now);
        plan(entry, now);
        Optional<RunOutcome> skip = operations.skipReason(entry.task.action());
        if (skip.isPresent()) {
            boolean news = !skip.get().equals(entry.state.outcome());
            entry.state = entry.state.withOutcome(skip.get());
            if (news) {
                store(entry);
            }
            return;
        }
        store(entry);
        Duration lead = entry.task.action().lead();
        Duration left = Duration.between(now, planned);
        Duration shortest = lead.compareTo(SHORTEST_COUNTDOWN) < 0 ? lead : SHORTEST_COUNTDOWN;
        plannedRun.begin(entry.task, left.compareTo(shortest) < 0 ? shortest : left).exceptionally(error -> {
            logger.log(Level.SEVERE, error, () -> "The scheduled task \"" + entry.task.name() + "\" failed");
            return null;
        });
    }

    /**
     * Runs a task now.
     *
     * @param remaining until the planned moment, or {@code null} for a run by hand: its countdown has the full length
     */
    public CompletableFuture<RunOutcome> run(long id, Duration remaining) {
        Entry entry = entries.get(id);
        if (entry == null) {
            return CompletableFuture.completedFuture(RunOutcome.failed("schedule.error.unknown", String.valueOf(id)));
        }
        if (entry.countdown != null) {
            return CompletableFuture.completedFuture(RunOutcome.failed("schedule.error.already-running", entry.task.name()));
        }
        Instant now = clock.instant();
        if (remaining == null) {
            entry.state = entry.state.begunByHand(now);
        }
        Duration left = remaining == null ? entry.task.action().lead() : remaining;
        TaskOperations.Countdown[] own = new TaskOperations.Countdown[1];
        TaskOperations.Started started;
        try {
            // What everyone reads is in the server's language, not in that of the staff member who clicked "Run now".
            started = LocaleScope.call(null, () -> operations.start(entry.task, entry.state.rotation(), left, outcome -> {
                // Called off here already: that outcome is recorded where it was called off.
                if (own[0] != null && entry.countdown == own[0]) {
                    entry.countdown = null;
                    entry.dueAt = null;
                    finished(entry, outcome);
                }
            }));
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, e, () -> "The scheduled task \"" + entry.task.name() + "\" failed");
            RunOutcome failed = RunOutcome.failed("schedule.result.error");
            finished(entry, failed);
            return CompletableFuture.completedFuture(failed);
        }
        own[0] = started.countdown();
        entry.countdown = started.countdown();
        entry.dueAt = started.countdown() == null ? null : now.plus(left);
        entry.state = entry.state.withRotation(started.rotation());
        return onMain(started.outcome().exceptionally(error -> {
            logger.log(Level.SEVERE, error, () -> "The scheduled task \"" + entry.task.name() + "\" failed");
            return RunOutcome.failed("schedule.result.error");
        }), outcome -> {
            finished(entry, outcome);
            return outcome;
        });
    }

    private void finished(Entry entry, RunOutcome outcome) {
        entry.state = entry.state.withOutcome(outcome);
        store(entry);
    }

    // --- Planning ---------------------------------------------------------------

    private void plan(Entry entry, Instant now) {
        entry.state = entry.state.under(entry.plan());
        entry.next = entry.task.enabled() && entry.task.runsOn(network.serverName()) ? next(entry, now) : null;
    }

    private Instant next(Entry entry, Instant now) {
        TaskState state = entry.state;
        if (state.deferredUntil() != null && Duration.between(state.deferredUntil(), now).compareTo(LATE) <= 0) {
            return state.deferredUntil();
        }
        if (entry.task.plan() instanceof SchedulePlan.Once once) {
            Instant at = once.at().atZone(zone.get()).toInstant();
            boolean settled = at.equals(state.skipUntil())
                    || (state.lastPlanned() != null && !state.lastPlanned().isBefore(at));
            return settled || Duration.between(at, now).compareTo(LATE_ONCE) > 0 ? null : at;
        }
        return PlanCalculator.next(entry.task.plan(),
                PlanCalculator.baseline(entry.task.plan(), now, state.lastPlanned(), state.skipUntil()), zone.get()).orElse(null);
    }

    private Duration allowedDelay(Entry entry) {
        return switch (entry.task.plan()) {
            case SchedulePlan.Once once when !entry.next.equals(entry.state.deferredUntil()) -> LATE_ONCE;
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
        int startedAt = changes;
        String key = serverKey();
        return repository.findAll().thenCompose(tasks -> repository.findStates(key)
                .thenCompose(states -> onMain(CompletableFuture.completedFuture(tasks), list -> {
                    if (startedAt != changes) {
                        // Someone changed a task in the meantime; the list may be from before that.
                        return reload();
                    }
                    apply(key, list, states);
                    return CompletableFuture.<Void>completedFuture(null);
                }))).thenCompose(inner -> inner);
    }

    private void apply(String key, List<ScheduledTask> tasks, Collection<TaskState> states) {
        Instant now = clock.instant();
        // The proxy may tell a network server its real name only after it started.
        boolean otherServer = !key.equals(loadedKey);
        loadedKey = key;
        usedZone = zone.get();
        Map<Long, TaskState> stored = new HashMap<>();
        states.forEach(state -> stored.put(state.taskId(), state));
        List<Long> known = tasks.stream().map(ScheduledTask::id).toList();
        List.copyOf(entries.keySet()).stream().filter(id -> !known.contains(id)).forEach(this::remove);
        for (ScheduledTask task : tasks) {
            Entry entry = entries.get(task.id());
            if (entry == null || otherServer) {
                TaskState state = stored.getOrDefault(task.id(), TaskState.fresh(task.id(), key));
                if (entry == null) {
                    entry = new Entry(task, state);
                    entries.put(task.id(), entry);
                } else {
                    entry.state = state;
                }
            }
            if (!entry.task.equals(task)) {
                put(task);
            }
            plan(entry, now);
            noteMissed(entry, now);
        }
        loaded = true;
    }

    /** A one-time task whose time passed while the server was down says so instead of "never ran". */
    private void noteMissed(Entry entry, Instant now) {
        RunOutcome missed = RunOutcome.skipped("schedule.result.missed");
        if (entry.next == null && entry.task.enabled() && entry.task.runsOn(network.serverName()) && entry.countdown == null
                && entry.task.plan() instanceof SchedulePlan.Once once && entry.state.lastPlanned() == null
                && entry.state.skipUntil() == null && !missed.equals(entry.state.outcome())
                && once.at().atZone(zone.get()).toInstant().isBefore(now)) {
            finished(entry, missed);
        }
    }

    /** Another server changed a task. */
    public void onNetworkChange() {
        reload().exceptionally(error -> {
            logger.log(Level.WARNING, "Could not read the scheduled tasks again after a change on another server", error);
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
        future.whenComplete((value, error) -> {
            if (error != null) {
                result.completeExceptionally(error);
                return;
            }
            scheduler.runOnMainThread(() -> {
                try {
                    result.complete(then.apply(value));
                } catch (RuntimeException e) {
                    result.completeExceptionally(e);
                }
            });
        });
        return result;
    }
}
