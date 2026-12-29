package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.action.ScheduleActions.EditInput;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import dev.universaladmin.scheduler.TaskScheduler;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Material;

/** A schedule without a server: a clock the test turns, a database in memory, and kinds that write down what they were asked. */
abstract class ScheduleBench {

    static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    static final What MESSAGE = new What("message", 0);
    /** Stops the server, with a countdown of 15 minutes. */
    static final What RESTART = new What("restart", 900);
    /** The same without stopping anything. */
    static final What CLEAN_UP = new What("clean-up", 900);
    static final What RESTART_AT_ONCE = new What("restart", 0);

    final TestClock clock = new TestClock(berlin("2026-06-10T12:00:30"));
    final Repository repository = new Repository();

    final class Server {

        final Operations operations = new Operations();
        final Kinds kinds = new Kinds(operations.kinds, LOGGER);
        final NetworkService network;
        final ScheduleService service;
        ZoneId zone;

        Server(String name) {
            this(name, false);
        }

        Server(String name, ZoneId zone) {
            this(name, false, zone);
        }

        Server(String name, boolean inNetwork) {
            this(name, inNetwork, BERLIN);
        }

        Server(String name, boolean inNetwork, ZoneId zone) {
            this.zone = zone;
            this.network = network(name, inNetwork);
            this.service = new ScheduleService(repository, kinds, operations.host, network, INLINE, clock, () -> this.zone, LOGGER);
            service.reload().join();
        }

        long create(String name, SchedulePlan plan, What what) {
            return service.create(what.draft(name, null, plan), "Admin").join().id();
        }

        /** What somebody saves who sees the task as it is right now. */
        EditInput input(long id, TaskDraft draft) {
            return new EditInput(id, service.task(id).map(TaskView::task).map(TaskDraft::of).orElse(draft), draft);
        }

        CompletableFuture<TaskChange> edit(long id, TaskDraft draft) {
            return service.edit(id, input(id, draft).shown(), draft);
        }

        void pass(Duration time) {
            for (long second = 0; second < time.toSeconds(); second++) {
                clock.advance(Duration.ofSeconds(1));
                service.tick();
            }
        }

        TaskView only() {
            assertEquals(1, service.tasks().size());
            return service.tasks().getFirst();
        }

        TaskView task(String name) {
            return service.find(name).orElseThrow();
        }
    }

    /** A kind of task of this test, and its only option: how long before the time it begins. */
    record What(String kind, int leadSeconds) {

        TaskDraft draft(String name, String server, SchedulePlan plan) {
            return new TaskDraft(name, server, plan, Key.of("test", kind), TaskOptions.NONE.with("lead", leadSeconds));
        }
    }

    record Start(String task, Instant at, Duration remaining, int memory) {
    }

    /** What the tasks of one server did. */
    final class Operations {

        final TaskKindRegistry kinds = new TaskKindRegistry();
        final TaskHost host = mock(TaskHost.class);
        final List<Start> starts = new ArrayList<>();
        final List<Optional<LocalTime>> cancelled = new ArrayList<>();
        final List<String> languages = new ArrayList<>();
        Optional<TaskOutcome> skip = Optional.empty();
        TaskStart last;

        Operations() {
            for (String kind : List.of("message", "restart", "clean-up", "broken")) {
                kinds.register(new Kind(kind, this));
            }
        }

        long count(String task) {
            return starts.stream().filter(start -> start.task().equals(task)).count();
        }
    }

    /** Tests of kinds with mistakes overwrite what they need. */
    class Kind implements TaskKind {

        final Key id;
        final Operations operations;

        Kind(String name, Operations operations) {
            this.id = Key.of("test", name);
            this.operations = operations;
        }

        @Override
        public Key id() {
            return id;
        }

        @Override
        public MessageKey name() {
            return MessageKey.of("test." + id.name());
        }

        @Override
        public MessageKey description() {
            return name();
        }

        @Override
        public Material icon() {
            return Material.CLOCK;
        }

        @Override
        public String summary(TaskOptions options) {
            return id.name();
        }

        @Override
        public List<PermissionNode> permissions(TaskOptions options) {
            return List.of();
        }

        @Override
        public boolean stopsServer() {
            return id.name().equals("restart");
        }

        @Override
        public Duration lead(TaskOptions options) {
            return Duration.ofSeconds(options.number("lead", 0));
        }

        @Override
        public Optional<TaskOutcome> skip(TaskOptions options) {
            return operations.skip;
        }

        @Override
        public TaskRun start(TaskStart start) {
            if (id.name().equals("broken")) {
                throw new IllegalStateException("boom");
            }
            operations.last = start;
            operations.languages.add(LocaleScope.current());
            operations.starts.add(new Start(start.taskName(), clock.instant(), start.remaining(), start.memory()));
            start.remember(start.memory() + 1);
            TaskOutcome done = TaskOutcome.done(MessageKey.of("test.done"));
            return start.remaining().isZero() ? TaskRun.of(done) : TaskRun.countdown(done, movedTo -> {
                operations.languages.add(LocaleScope.current());
                operations.cancelled.add(Optional.ofNullable(movedTo));
            });
        }
    }

    static final class Repository implements ScheduleRepository {

        final Map<Long, ScheduledTask> tasks = new LinkedHashMap<>();
        final Map<String, TaskState> states = new LinkedHashMap<>();
        long lastId;
        int stateWrites;
        /** If set, changes wait here until the test runs them. */
        List<Runnable> waiting;
        boolean broken;

        @Override
        public CompletableFuture<Optional<ScheduledTask>> findById(Long id) {
            return CompletableFuture.completedFuture(Optional.ofNullable(tasks.get(id)));
        }

        @Override
        public CompletableFuture<List<ScheduledTask>> findAll() {
            return CompletableFuture.completedFuture(List.copyOf(tasks.values()));
        }

        @Override
        public CompletableFuture<ScheduledTask> save(ScheduledTask task) {
            ScheduledTask stored = task.id() == 0 ? task.withId(++lastId) : task;
            tasks.put(stored.id(), stored);
            return CompletableFuture.completedFuture(stored);
        }

        @Override
        public CompletableFuture<Boolean> update(ScheduledTask task, Instant before) {
            return write(() -> {
                ScheduledTask stored = tasks.get(task.id());
                return stored != null && stored.updatedAt().equals(before) && tasks.replace(task.id(), task) != null;
            });
        }

        @Override
        public CompletableFuture<Void> deleteById(Long id) {
            return write(() -> {
                tasks.remove(id);
                return null;
            });
        }

        <T> CompletableFuture<T> write(Supplier<T> change) {
            if (broken) {
                return CompletableFuture.failedFuture(new IllegalStateException("database away"));
            }
            if (waiting == null) {
                return CompletableFuture.completedFuture(change.get());
            }
            CompletableFuture<T> result = new CompletableFuture<>();
            waiting.add(() -> result.complete(change.get()));
            return result;
        }

        /** The database answers everything it was asked, and what that leads to. */
        void answer() {
            while (!waiting.isEmpty()) {
                waiting.removeFirst().run();
            }
            waiting = null;
        }

        @Override
        public CompletableFuture<List<TaskState>> findStates(String serverKey) {
            return CompletableFuture.completedFuture(states.values().stream().filter(state -> state.serverKey().equals(serverKey)).toList());
        }

        @Override
        public CompletableFuture<Void> saveState(TaskState state) {
            stateWrites++;
            states.put(state.taskId() + "@" + state.serverKey(), state);
            return CompletableFuture.completedFuture(null);
        }
    }

    static final class TestClock extends Clock {

        Instant now;

        TestClock(Instant now) {
            this.now = now;
        }

        void set(String berlinTime) {
            now = berlin(berlinTime);
        }

        void advance(Duration time) {
            now = now.plus(time);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    static final Logger LOGGER = Logger.getLogger("schedule-test");

    static {
        // One test breaks a task on purpose.
        LOGGER.setLevel(Level.OFF);
    }

    static final TaskScheduler INLINE = new TaskScheduler() {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    };

    static NetworkService network(String name, boolean enabled) {
        if (!enabled) {
            // Asked every second, for weeks: a mock takes longer to answer than everything else together.
            return (NetworkService) Proxy.newProxyInstance(NetworkService.class.getClassLoader(), new Class<?>[] {NetworkService.class},
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "enabled" -> false;
                        case "serverName" -> name;
                        case "serverNameKnown" -> true;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
        NetworkService network = mock(NetworkService.class);
        when(network.enabled()).thenReturn(true);
        when(network.serverName()).thenReturn(name);
        when(network.serverNameKnown()).thenReturn(true);
        return network;
    }

    static SchedulePlan daily(String time) {
        return new SchedulePlan.Daily(List.of(LocalTime.parse(time)));
    }

    static Instant berlin(String local) {
        return LocalDateTime.parse(local).atZone(BERLIN).toInstant();
    }
}
