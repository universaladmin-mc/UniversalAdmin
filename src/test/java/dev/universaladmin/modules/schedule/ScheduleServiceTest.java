package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

/** The schedule against a clock the test turns: when runs begin, and that each of them happens exactly once. */
class ScheduleServiceTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final What MESSAGE = new What("message", 0);
    private static final What RESTART = new What("restart", 900);
    private static final What RESTART_AT_ONCE = new What("restart", 0);

    private final TestClock clock = new TestClock(berlin("2026-06-10T12:00:30"));
    private final Repository repository = new Repository();

    @Test
    void anAnnouncementEveryMinuteRunsExactlyOncePerMinute() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);

        server.pass(Duration.ofHours(1));

        assertEquals(60, server.operations.starts.size());
        assertEquals(60, server.operations.starts.stream().map(start -> start.at().getEpochSecond() / 60).distinct().count());
        assertTrue(server.operations.starts.stream().allMatch(start -> start.at().getEpochSecond() % 60 == 0));
    }

    @Test
    void severalTextsTakeTurnsAlsoAfterARestart() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        server.pass(Duration.ofMinutes(3));

        Server restarted = new Server("local");
        restarted.pass(Duration.ofMinutes(2));

        assertEquals(List.of(-1, 0, 1), server.operations.starts.stream().map(Start::memory).toList());
        assertEquals(List.of(2, 3), restarted.operations.starts.stream().map(Start::memory).toList());
    }

    @Test
    void aRestartHappensAtThePlannedTimeAndItsCountdownBefore() {
        clock.set("2026-06-10T03:00");
        Server server = new Server("local");
        server.create("Restart", daily("04:00"), RESTART);

        server.pass(Duration.ofMinutes(59));

        assertEquals(1, server.operations.starts.size());
        assertEquals(berlin("2026-06-10T03:45"), server.operations.starts.getFirst().at());
        assertEquals(Duration.ofMinutes(15), server.operations.starts.getFirst().remaining());
        TaskView view = server.only();
        assertEquals(berlin("2026-06-10T04:00"), view.dueAt());
        assertEquals(berlin("2026-06-11T04:00"), view.next());
    }

    @Test
    void aRestartByHandDuringTheCountdownIsTheRestartOfThatNight() {
        clock.set("2026-06-10T03:44:50");
        Server server = new Server("local");
        server.create("Restart", daily("04:00"), RESTART);
        server.pass(Duration.ofMinutes(5));
        assertEquals(1, server.operations.starts.size());

        Server restarted = new Server("local");
        restarted.pass(Duration.ofMinutes(30));

        assertEquals(0, restarted.operations.starts.size());
        assertEquals(berlin("2026-06-11T04:00"), restarted.only().next());
    }

    @Test
    void aServerThatStartsDuringTheWarningTimeCountsDownTheRest() {
        clock.set("2026-06-10T03:00");
        new Server("local").create("Restart", daily("04:00"), RESTART);

        clock.set("2026-06-10T03:57");
        Server server = new Server("local");
        server.pass(Duration.ofSeconds(1));

        assertEquals(Duration.ofSeconds(179), server.operations.starts.getFirst().remaining());
    }

    @Test
    void missedRunsAreNotMadeUpFor() {
        clock.set("2026-06-10T03:00");
        Server server = new Server("local");
        server.create("Restart", daily("04:00"), RESTART);
        server.create("Tips", new SchedulePlan.Every(30), MESSAGE);

        clock.set("2026-06-10T09:10");
        Server later = new Server("local");
        later.pass(Duration.ofMinutes(19));

        assertEquals(0, later.operations.starts.size());
        assertEquals(berlin("2026-06-11T04:00"), later.task("Restart").next());
        assertEquals(berlin("2026-06-10T09:30"), later.task("Tips").next());
    }

    @Test
    void aOneTimeRunMayBeAFewMinutesLate() {
        SchedulePlan once = new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00"));
        new Server("local").create("Event", once, MESSAGE);

        clock.set("2026-06-10T20:04");
        Server server = new Server("local");
        server.pass(Duration.ofMinutes(10));

        assertEquals(1, server.operations.starts.size());
        assertTrue(server.only().over());
        // And never again, also not after another start within those minutes.
        clock.set("2026-06-10T20:04:30");
        Server again = new Server("local");
        again.pass(Duration.ofMinutes(5));
        assertEquals(0, again.operations.starts.size());
    }

    @Test
    void aOneTimeRunThatWasMissedSaysSo() {
        new Server("local").create("Event", new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00")), MESSAGE);

        clock.set("2026-06-10T20:06");
        Server server = new Server("local");
        server.pass(Duration.ofMinutes(1));

        assertEquals(0, server.operations.starts.size());
        assertEquals("schedule.result.missed", server.only().state().outcome().key().value());
        assertTrue(server.only().over());
    }

    // --- The clock ------------------------------------------------------------------

    @Test
    void aClockSetForwardSkipsWhatLiesBetween() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(5), MESSAGE);
        server.pass(Duration.ofMinutes(1));

        clock.set("2026-06-10T15:02");
        server.pass(Duration.ofMinutes(4));

        assertEquals(List.of(berlin("2026-06-10T15:05")), server.operations.starts.stream().map(Start::at).toList());
    }

    @Test
    void aClockSetBackDoesNotRepeatTheRestartNorSilenceTheTips() {
        clock.set("2026-06-10T03:59:50");
        Server server = new Server("local");
        server.create("Restart", daily("04:00"), RESTART_AT_ONCE);
        server.create("Tips", new SchedulePlan.Every(5), MESSAGE);
        server.pass(Duration.ofSeconds(20));
        assertEquals(2, server.operations.starts.size());
        server.operations.starts.clear();

        clock.set("2026-06-10T02:00:10");
        server.pass(Duration.ofHours(2).plusMinutes(1));

        assertEquals(0, server.operations.count("Restart"));
        assertEquals(24, server.operations.count("Tips"));
    }

    @Test
    void aSmallCorrectionOfTheClockDoesNotRepeatARun() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        server.pass(Duration.ofSeconds(31));
        assertEquals(1, server.operations.starts.size());

        clock.set("2026-06-10T12:00:57");
        server.pass(Duration.ofSeconds(40));

        assertEquals(1, server.operations.starts.size());
    }

    @Test
    void aFrozenServerRunsATaskLateButNotTwice() {
        Server server = new Server("local");
        server.create("Restart", daily("12:30"), RESTART_AT_ONCE);
        server.pass(Duration.ofMinutes(29));

        clock.set("2026-06-10T12:30:45");
        server.pass(Duration.ofMinutes(5));

        assertEquals(1, server.operations.starts.size());
    }

    @Test
    void anotherTimeZoneMovesTheNextRun() {
        Server server = new Server("local");
        server.create("Restart", daily("20:00"), RESTART);
        assertEquals(berlin("2026-06-10T20:00"), server.only().next());

        server.zone = ZoneOffset.UTC;
        server.pass(Duration.ofSeconds(1));

        assertEquals(Instant.parse("2026-06-10T20:00:00Z"), server.only().next());
    }

    // --- Staff ------------------------------------------------------------------------

    @Test
    void skippingBeforehandLeavesOutOneRun() {
        Server server = new Server("local");
        long id = server.create("Restart", daily("20:00"), RESTART);

        assertEquals(Optional.of(berlin("2026-06-10T20:00")), server.service.skip(id, "Admin"));
        assertEquals(berlin("2026-06-11T20:00"), server.only().next());

        Server restarted = new Server("local");
        assertEquals(berlin("2026-06-11T20:00"), restarted.only().next());
    }

    @Test
    void skippingDuringTheCountdownCallsItOff() {
        clock.set("2026-06-10T19:44:59");
        Server server = new Server("local");
        long id = server.create("Restart", daily("20:00"), RESTART);
        server.pass(Duration.ofMinutes(5));

        assertEquals(Optional.of(berlin("2026-06-10T20:00")), server.service.skip(id, "Admin"));
        server.pass(Duration.ofMinutes(20));

        assertEquals(List.of(Optional.empty()), server.operations.cancelled);
        assertEquals(1, server.operations.starts.size());
        assertFalse(server.only().countingDown());
        assertEquals("schedule.result.called-off", server.only().state().outcome().key().value());
        assertEquals(berlin("2026-06-11T20:00"), server.only().next());
    }

    @Test
    void postponingMovesTheCountdownAndSurvivesARestart() {
        clock.set("2026-06-10T03:44:59");
        Server server = new Server("local");
        long id = server.create("Restart", daily("04:00"), RESTART);
        server.pass(Duration.ofMinutes(5));

        assertEquals(Optional.of(berlin("2026-06-10T05:00")), server.service.postpone(id, Duration.ofHours(1), "Admin"));
        assertEquals(List.of(Optional.of(LocalTime.of(5, 0))), server.operations.cancelled);
        assertTrue(server.only().postponed());

        Server restarted = new Server("local");
        restarted.pass(Duration.ofMinutes(90));

        assertEquals(1, restarted.operations.starts.size());
        assertEquals(berlin("2026-06-10T04:45"), restarted.operations.starts.getFirst().at());
        assertEquals(berlin("2026-06-11T04:00"), restarted.only().next());
    }

    @Test
    void changingATaskCallsOffItsCountdownRenamingItDoesNot() {
        clock.set("2026-06-10T19:44:59");
        Server server = new Server("local");
        long id = server.create("Restart", daily("20:00"), RESTART);
        server.pass(Duration.ofMinutes(5));

        server.service.edit(id, RESTART.draft("Evening restart", null, daily("20:00"))).join();
        assertTrue(server.only().countingDown());

        server.service.edit(id, RESTART.draft("Evening restart", null, daily("21:00"))).join();
        assertFalse(server.only().countingDown());
        assertEquals(berlin("2026-06-10T21:00"), server.only().next());
    }

    @Test
    void switchingOffStopsEverythingAndOnStartsAgain() {
        Server server = new Server("local");
        long id = server.create("Tips", new SchedulePlan.Every(1), MESSAGE);

        server.service.setEnabled(id, false).join();
        server.pass(Duration.ofMinutes(5));
        assertEquals(0, server.operations.starts.size());
        assertNull(server.only().next());

        server.service.setEnabled(id, true).join();
        server.pass(Duration.ofMinutes(5));
        assertEquals(5, server.operations.starts.size());
    }

    @Test
    void aRunByHandLeavesThePlanAlone() {
        Server server = new Server("local");
        long id = server.create("Restart", daily("20:00"), RESTART);

        server.service.run(id, null).join();

        assertEquals(Duration.ofMinutes(15), server.operations.starts.getFirst().remaining());
        assertEquals(berlin("2026-06-10T20:00"), server.only().next());
        assertEquals("schedule.error.already-running", server.service.run(id, null).join().key().value());
    }

    @Test
    void whatEveryoneReadsIsNotInTheLanguageOfWhoeverClicked() {
        Server server = new Server("local");
        long id = server.create("Restart", daily("20:00"), RESTART);

        LocaleScope.run("de_DE", () -> {
            server.service.run(id, null).join();
            server.service.skip(id, "Admin");
        });

        assertEquals(Arrays.asList(null, null), server.operations.languages);
    }

    @Test
    void aCountdownStoppedElsewhereIsRecorded() {
        clock.set("2026-06-10T19:44:59");
        Server server = new Server("local");
        server.create("Restart", daily("20:00"), RESTART);
        server.pass(Duration.ofMinutes(1));

        // /admin server cancel
        server.operations.last.finished(TaskOutcome.skipped(MessageKey.of("server.task.countdown-cancelled")));

        assertFalse(server.only().countingDown());
        assertEquals("server.task.countdown-cancelled", server.only().state().outcome().key().value());
    }

    @Test
    void tasksAreFoundByNumberAndByName() {
        Server server = new Server("local");
        long id = server.create("Nächtlicher Neustart", daily("04:00"), RESTART);
        long number = server.create("7", daily("05:00"), RESTART);

        assertEquals(id, server.service.find("nächtlicher-neustart").orElseThrow().task().id());
        assertEquals(id, server.service.find("Nächtlicher Neustart").orElseThrow().task().id());
        assertEquals(id, server.service.find("#" + id).orElseThrow().task().id());
        assertEquals(number, server.service.find("7").orElseThrow().task().id());
        assertTrue(server.service.find("nothing").isEmpty());
        assertTrue(server.service.nameTaken("nächtlicher  neustart", 0));
        assertFalse(server.service.nameTaken("nächtlicher  neustart", id));
    }

    // --- Things going wrong -------------------------------------------------------------

    @Test
    void aTaskThatThrowsDoesNotStopTheOthers() {
        Server server = new Server("local");
        server.create("Broken", new SchedulePlan.Every(1), new What("broken", 0));
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);

        server.pass(Duration.ofMinutes(3));

        assertEquals(3, server.operations.count("Tips"));
        assertEquals(TaskOutcome.Status.FAILED, server.task("Broken").state().outcome().status());
        assertEquals(berlin("2026-06-10T12:04"), server.task("Broken").next());
    }

    @Test
    void aRunWithoutAnyoneToSeeItIsSkippedAndStoredOnce() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        server.operations.skip = Optional.of(TaskOutcome.skipped(MessageKey.of("server.task.announcement.nobody-online")));
        int before = repository.stateWrites;

        server.pass(Duration.ofMinutes(10));

        assertEquals(0, server.operations.starts.size());
        assertEquals(1, repository.stateWrites - before);
        assertEquals("server.task.announcement.nobody-online", server.only().state().outcome().key().value());
    }

    @Test
    void aTaskWhoseKindIsGoneWaitsUntilItIsBack() {
        Server server = new Server("local");
        long id = server.create("Backup", new SchedulePlan.Every(1), MESSAGE);
        TaskKind backup = server.operations.kinds.get(MESSAGE.draft("", null, null).kind()).orElseThrow();
        server.operations.kinds.unregister(backup.id());
        server.pass(Duration.ofMinutes(3));

        assertEquals(0, server.operations.starts.size());
        assertNull(server.only().kind());
        assertNull(server.only().next());
        assertFalse(server.only().over());
        assertEquals("schedule.error.kind-unknown", server.service.run(id, null).join().key().value());

        server.operations.kinds.register(backup);
        server.pass(Duration.ofMinutes(3));

        assertEquals(3, server.operations.starts.size());
    }

    @Test
    void aKindThatGoesDuringItsCountdownCallsItOff() {
        clock.set("2026-06-10T19:44:59");
        Server server = new Server("local");
        server.create("Restart", daily("20:00"), RESTART);
        server.pass(Duration.ofMinutes(1));

        server.operations.kinds.unregister(Key.of("test", "restart"));
        server.pass(Duration.ofMinutes(1));

        assertEquals(List.of(Optional.empty()), server.operations.cancelled);
        assertFalse(server.only().countingDown());
        assertEquals("schedule.result.kind-gone", server.only().state().outcome().key().value());
    }

    @Test
    void aRunKnowsItsTimeAndTellsStaff() {
        clock.set("2026-06-10T19:44:59");
        Server server = new Server("local");
        server.create("Restart", daily("20:00"), RESTART);
        server.pass(Duration.ofMinutes(1));

        server.operations.last.tellStaff(Duration.ofMinutes(5));

        assertEquals(LocalTime.of(20, 0), server.operations.last.at());
        verify(server.operations.host).tellStaff(server.only().task(), LocalTime.of(20, 0), Duration.ofMinutes(5));
    }

    @Test
    void nothingRunsBeforeTheTasksAreLoaded() {
        ScheduleService service = new ScheduleService(repository, new TaskKindRegistry(), mock(TaskHost.class), network("local", false), INLINE, clock, () -> BERLIN, LOGGER);

        service.tick();

        assertFalse(service.loaded());
    }

    // --- Network ----------------------------------------------------------------------------

    @Test
    void aNetworkWideTaskRunsOncePerServer() {
        Server lobby = new Server("lobby", true);
        lobby.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        Server survival = new Server("survival", true);

        for (int second = 0; second < 180; second++) {
            clock.advance(Duration.ofSeconds(1));
            lobby.service.tick();
            survival.service.tick();
        }

        assertEquals(3, lobby.operations.starts.size());
        assertEquals(3, survival.operations.starts.size());
    }

    @Test
    void aTaskOfOneServerRunsOnlyThere() {
        Server lobby = new Server("lobby", true);
        lobby.service.create(RESTART.draft("Restart", "survival", daily("20:00")), "Admin").join();
        Server survival = new Server("survival", true);

        assertNull(lobby.only().next());
        assertFalse(lobby.only().here());
        assertEquals(berlin("2026-06-10T20:00"), survival.only().next());
    }

    @Test
    void anotherServersChangeArrivesAndKeepsWhatHappenedHere() {
        Server lobby = new Server("lobby", true);
        long id = lobby.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        Server survival = new Server("survival", true);
        survival.pass(Duration.ofMinutes(2));

        lobby.service.setEnabled(id, false).join();
        verify(lobby.network, org.mockito.Mockito.atLeastOnce()).publish(eq(ScheduleService.NETWORK_TOPIC), any());
        survival.service.onNetworkChange();

        assertFalse(survival.only().task().enabled());
        assertEquals(1, survival.only().state().memory());

        lobby.service.delete(id).join();
        survival.service.onNetworkChange();
        assertTrue(survival.service.tasks().isEmpty());
    }

    // --- Stand-ins ------------------------------------------------------------------------------

    private final class Server {

        private final Operations operations = new Operations();
        private final NetworkService network;
        private final ScheduleService service;
        private ZoneId zone = BERLIN;

        private Server(String name) {
            this(name, false);
        }

        private Server(String name, boolean inNetwork) {
            this.network = network(name, inNetwork);
            this.service = new ScheduleService(repository, operations.kinds, operations.host, network, INLINE, clock, () -> zone, LOGGER);
            service.reload().join();
        }

        private long create(String name, SchedulePlan plan, What what) {
            return service.create(what.draft(name, null, plan), "Admin").join().id();
        }

        private void pass(Duration time) {
            for (long second = 0; second < time.toSeconds(); second++) {
                clock.advance(Duration.ofSeconds(1));
                service.tick();
            }
        }

        private TaskView only() {
            assertEquals(1, service.tasks().size());
            return service.tasks().getFirst();
        }

        private TaskView task(String name) {
            return service.find(name).orElseThrow();
        }
    }

    /** A kind of task of this test, and its only option: how long before the time it begins. */
    private record What(String kind, int leadSeconds) {

        private TaskDraft draft(String name, String server, SchedulePlan plan) {
            return new TaskDraft(name, server, plan, Key.of("test", kind), TaskOptions.NONE.with("lead", leadSeconds));
        }
    }

    private record Start(String task, Instant at, Duration remaining, int memory) {
    }

    /** What the tasks of one server did. */
    private final class Operations {

        private final TaskKindRegistry kinds = new TaskKindRegistry();
        private final TaskHost host = mock(TaskHost.class);
        private final List<Start> starts = new ArrayList<>();
        private final List<Optional<LocalTime>> cancelled = new ArrayList<>();
        private final List<String> languages = new ArrayList<>();
        private Optional<TaskOutcome> skip = Optional.empty();
        private TaskStart last;

        private Operations() {
            for (String kind : List.of("message", "restart", "broken")) {
                kinds.register(new Kind(kind, this));
            }
        }

        private long count(String task) {
            return starts.stream().filter(start -> start.task().equals(task)).count();
        }
    }

    private final class Kind implements TaskKind {

        private final Key id;
        private final Operations operations;

        private Kind(String name, Operations operations) {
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

    private static final class Repository implements ScheduleRepository {

        private final Map<Long, ScheduledTask> tasks = new LinkedHashMap<>();
        private final Map<String, TaskState> states = new LinkedHashMap<>();
        private long lastId;
        private int stateWrites;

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
        public CompletableFuture<Void> deleteById(Long id) {
            tasks.remove(id);
            return CompletableFuture.completedFuture(null);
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

    private static final class TestClock extends Clock {

        private Instant now;

        private TestClock(Instant now) {
            this.now = now;
        }

        private void set(String berlinTime) {
            now = berlin(berlinTime);
        }

        private void advance(Duration time) {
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

    private static final Logger LOGGER = Logger.getLogger("schedule-test");

    static {
        // One test breaks a task on purpose.
        LOGGER.setLevel(Level.OFF);
    }

    private static final TaskScheduler INLINE = new TaskScheduler() {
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

    private static NetworkService network(String name, boolean enabled) {
        NetworkService network = mock(NetworkService.class);
        when(network.enabled()).thenReturn(enabled);
        when(network.serverName()).thenReturn(name);
        return network;
    }

    private static SchedulePlan daily(String time) {
        return new SchedulePlan.Daily(List.of(LocalTime.parse(time)));
    }

    private static Instant berlin(String local) {
        return LocalDateTime.parse(local).atZone(BERLIN).toInstant();
    }
}
