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

import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.network.NetworkService;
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
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** The schedule against a clock the test turns: when runs begin, and that each of them happens exactly once. */
class ScheduleServiceTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final TaskAction MESSAGE =
            new TaskAction.Announcement(TaskAction.Channel.CHAT, List.of("a", "b"), TaskAction.Order.IN_TURN, 1, null);
    private static final TaskAction RESTART = new TaskAction.Shutdown(true, List.of(900, 300, 60, 10));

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

        assertEquals(List.of(-1, 0, 1), server.operations.starts.stream().map(Start::rotation).toList());
        assertEquals(List.of(2, 3), restarted.operations.starts.stream().map(Start::rotation).toList());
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
        assertEquals("schedule.result.missed", server.only().state().outcome().key());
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
        server.create("Restart", daily("04:00"), new TaskAction.Shutdown(true, List.of()));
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
        server.create("Restart", daily("12:30"), new TaskAction.Shutdown(true, List.of()));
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
        assertEquals("schedule.result.called-off", server.only().state().outcome().key());
        assertEquals(berlin("2026-06-11T20:00"), server.only().next());
    }

    @Test
    void postponingMovesTheCountdownAndSurvivesARestart() {
        clock.set("2026-06-10T03:44:59");
        Server server = new Server("local");
        long id = server.create("Restart", daily("04:00"), RESTART);
        server.pass(Duration.ofMinutes(5));

        assertEquals(Optional.of(berlin("2026-06-10T05:00")), server.service.postpone(id, Duration.ofHours(1), "Admin"));
        assertEquals(List.of(Optional.of(berlin("2026-06-10T05:00"))), server.operations.cancelled);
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

        server.service.edit(id, new TaskDraft("Evening restart", null, daily("20:00"), RESTART)).join();
        assertTrue(server.only().countingDown());

        server.service.edit(id, new TaskDraft("Evening restart", null, daily("21:00"), RESTART)).join();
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
        assertEquals("schedule.error.already-running", server.service.run(id, null).join().key());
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
        server.operations.later.accept(RunOutcome.skipped("schedule.result.countdown-cancelled"));

        assertFalse(server.only().countingDown());
        assertEquals("schedule.result.countdown-cancelled", server.only().state().outcome().key());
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
        server.create("Broken", new SchedulePlan.Every(1), new TaskAction.Commands(List.of("boom")));
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);

        server.pass(Duration.ofMinutes(3));

        assertEquals(3, server.operations.count("Tips"));
        assertEquals(RunOutcome.Status.FAILED, server.task("Broken").state().outcome().status());
        assertEquals(berlin("2026-06-10T12:04"), server.task("Broken").next());
    }

    @Test
    void aRunWithoutAnyoneToSeeItIsSkippedAndStoredOnce() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        server.operations.skip = Optional.of(RunOutcome.skipped("schedule.result.nobody-online"));
        int before = repository.stateWrites;

        server.pass(Duration.ofMinutes(10));

        assertEquals(0, server.operations.starts.size());
        assertEquals(1, repository.stateWrites - before);
        assertEquals("schedule.result.nobody-online", server.only().state().outcome().key());
    }

    @Test
    void nothingRunsBeforeTheTasksAreLoaded() {
        ScheduleService service = new ScheduleService(repository, new Operations(), network("local", false), INLINE, clock, () -> BERLIN, LOGGER);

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
        lobby.service.create(new TaskDraft("Restart", "survival", daily("20:00"), RESTART), "Admin").join();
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
        assertEquals(1, survival.only().state().rotation());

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
            this.service = new ScheduleService(repository, operations, network, INLINE, clock, () -> zone, LOGGER);
            service.reload().join();
        }

        private long create(String name, SchedulePlan plan, TaskAction action) {
            return service.create(new TaskDraft(name, null, plan, action), "Admin").join().id();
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

    private record Start(String task, Instant at, Duration remaining, int rotation) {
    }

    private final class Operations implements TaskOperations {

        private final List<Start> starts = new ArrayList<>();
        private final List<Optional<Instant>> cancelled = new ArrayList<>();
        private final List<String> languages = new ArrayList<>();
        private Optional<RunOutcome> skip = Optional.empty();
        private Consumer<RunOutcome> later;

        @Override
        public Optional<RunOutcome> skipReason(TaskAction action) {
            return skip;
        }

        @Override
        public Started start(ScheduledTask task, int rotation, Duration remaining, Consumer<RunOutcome> later) {
            if (task.action() instanceof TaskAction.Commands) {
                throw new IllegalStateException("boom");
            }
            languages.add(LocaleScope.current());
            starts.add(new Start(task.name(), clock.instant(), remaining, rotation));
            this.later = later;
            boolean countdown = !remaining.isZero();
            return new Started(CompletableFuture.completedFuture(RunOutcome.done("done")), rotation + 1,
                    countdown ? movedTo -> {
                        languages.add(LocaleScope.current());
                        cancelled.add(Optional.ofNullable(movedTo));
                    } : null);
        }

        private long count(String task) {
            return starts.stream().filter(start -> start.task().equals(task)).count();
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
