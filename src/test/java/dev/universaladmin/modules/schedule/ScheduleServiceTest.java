package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskStart;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The schedule against a clock the test turns: when runs begin, and that each of them happens exactly once. */
class ScheduleServiceTest extends ScheduleBench {

    @Test
    void anAnnouncementEveryMinuteRunsExactlyOncePerMinute() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);

        server.pass(Duration.ofHours(1));

        assertEquals(60, server.operations.starts.size());
        assertEquals(60, server.operations.starts.stream().map(start -> start.at().getEpochSecond() / 60).distinct().count());
        assertTrue(server.operations.starts.stream().allMatch(start -> start.at().getEpochSecond() % 60 == 0));
    }

    /** In a network the tasks are read again every minute - at 04:00:00.1, too, when the tick that starts it comes at 04:00:00.8. */
    @Test
    void aRunWhoseTimeHasJustComeIsNotForgottenWhenTheTasksAreReadAgain() {
        clock.set("2026-06-10T03:50");
        Server server = new Server("lobby", true);
        clock.set("2026-06-10T03:59:58");
        long id = server.create("Nightly", daily("04:00"), RESTART_AT_ONCE);
        server.create("Tips", new SchedulePlan.Every(5), MESSAGE);
        clock.advance(Duration.ofMillis(800));
        server.pass(Duration.ofSeconds(1));

        clock.advance(Duration.ofMillis(300));
        server.service.reload().join();
        assertEquals(berlin("2026-06-10T04:00"), server.task("Nightly").next());
        server.edit(id, RESTART_AT_ONCE.draft("Restart", null, daily("04:00"))).join();
        clock.advance(Duration.ofMillis(700));
        server.service.tick();
        server.service.reload().join();
        server.pass(Duration.ofMinutes(1));

        assertEquals(List.of("Tips", "Restart"), server.operations.starts.stream().map(Start::task).sorted(Comparator.reverseOrder()).toList());
        assertEquals(berlin("2026-06-11T04:00"), server.task("Restart").next());
    }

    /** The same moment for whoever skips it, and for somebody who has only just planned it. */
    @Test
    void aRunWhoseTimeHasJustComeCanBeSkippedAndIsNotDueForANewTask() {
        clock.set("2026-06-10T03:50");
        Server server = new Server("local");
        clock.set("2026-06-10T03:59:59");
        long id = server.create("Nightly", daily("04:00"), RESTART_AT_ONCE);
        server.service.tick();
        clock.advance(Duration.ofMillis(1500));
        assertEquals(Optional.of(berlin("2026-06-10T04:00")), server.service.skip(id, "Anna"));
        server.create("New", daily("04:00"), MESSAGE);

        server.pass(Duration.ofMinutes(2));

        assertEquals(List.of(), server.operations.starts);
        assertEquals(berlin("2026-06-11T04:00"), server.task("Nightly").next());
        assertEquals(berlin("2026-06-11T04:00"), server.task("New").next());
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
        new Server("local").create("Clean-up", daily("04:00"), CLEAN_UP);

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

    /** Slept over while the server was running: a frozen machine, or a laptop that was closed. */
    @Test
    void aOneTimeRunThatWasSleptThroughSaysSo() {
        clock.set("2026-06-10T19:00");
        Server server = new Server("local");
        server.create("Event", new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00")), MESSAGE);

        clock.set("2026-06-10T21:00");
        server.service.tick();

        assertTrue(server.only().over());
        assertEquals("schedule.result.missed", server.only().state().outcome().key().value());
    }

    @Test
    void aPostponedOneTimeRunThatWasMissedSaysSo() {
        clock.set("2026-06-10T19:00");
        Server server = new Server("local");
        long id = server.create("Event", new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00")), MESSAGE);
        server.service.postpone(id, Duration.ofHours(1), "A");

        clock.set("2026-06-11T09:00");
        Server later = new Server("local");

        assertTrue(later.only().over());
        assertEquals("schedule.result.missed", later.only().state().outcome().key().value());
    }

    /** Nobody restarts or stops a server that has just come back. */
    @Test
    void whatStopsTheServerIsNeverMadeUpFor() {
        clock.set("2026-06-10T18:00");
        new Server("local").create("Restart", new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00")), RESTART);

        clock.set("2026-06-10T20:04");
        Server server = new Server("local");
        server.pass(Duration.ofMinutes(10));

        assertEquals(0, server.operations.starts.size());
        assertEquals("schedule.result.missed", server.only().state().outcome().key().value());
    }

    @Test
    void aServerThatHasJustStartedIsNotRestarted() {
        clock.set("2026-06-10T03:00");
        new Server("local").create("Restart", daily("04:00"), RESTART);

        clock.set("2026-06-11T03:59:55");
        Server server = new Server("local");
        assertEquals(berlin("2026-06-12T04:00"), server.only().next());
        server.pass(Duration.ofMinutes(10));
        assertEquals(0, server.operations.starts.size());

        clock.set("2026-06-12T03:50");
        Server early = new Server("local");
        early.pass(Duration.ofSeconds(1));
        assertEquals(berlin("2026-06-12T04:00"), early.only().dueAt(), "ten minutes are enough to be told about it");
    }

    @Test
    void aFinishedOneTimeRunStaysFinishedInAnotherTimeZone() {
        clock.set("2026-06-10T19:59:59");
        Server server = new Server("local");
        server.create("Event", new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00")), MESSAGE);
        server.pass(Duration.ofSeconds(5));
        assertEquals(1, server.operations.starts.size());

        server.zone = ZoneId.of("America/New_York");
        server.pass(Duration.ofSeconds(1));
        assertTrue(server.only().over());
        server.pass(Duration.ofHours(7));

        assertEquals(1, server.operations.starts.size());
    }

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
        clock.set("2026-06-10T03:00");
        Server server = new Server("local");
        clock.set("2026-06-10T03:59:50");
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

        server.edit(id, RESTART.draft("Evening restart", null, daily("20:00"))).join();
        assertTrue(server.only().countingDown());

        server.edit(id, RESTART.draft("Evening restart", null, daily("21:00"))).join();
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
        verify(server.operations.host).tellStaff(server.only().task(), server.only().dueAt(), LocalTime.of(20, 0), Duration.ofMinutes(5));
    }

    @Test
    void aCountdownCanSayMoreAboutItselfUntilItIsOver() {
        clock.set("2026-06-10T19:44:59");
        Server server = new Server("local");
        long id = server.create("Restart", daily("20:00"), RESTART);
        server.pass(Duration.ofMinutes(1));
        TaskStart run = server.operations.last;
        assertTrue(run.planned());

        run.update(TaskOutcome.done(MessageKey.of("test.waited")));
        assertEquals("test.waited", server.only().state().outcome().key().value());
        assertEquals(1, server.only().state().runs().size());
        assertTrue(server.only().countingDown());

        server.service.skip(id, "Anna");
        run.update(TaskOutcome.done(MessageKey.of("test.too-late")));
        assertEquals("schedule.result.called-off", server.only().state().outcome().key().value());

        server.service.run(id, null).join();
        assertFalse(server.operations.last.planned());
    }

    @Test
    void nothingRunsBeforeTheTasksAreLoaded() {
        ScheduleService service = new ScheduleService(repository, new Kinds(new TaskKindRegistry(), LOGGER), mock(TaskHost.class), network("local", false), INLINE, clock, () -> BERLIN, LOGGER);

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

    /** The message of another server takes a moment, and without network mode there is none. */
    @Test
    void aChangeThisServerHasNotHeardOfIsNotOverwritten() {
        Server lobby = new Server("lobby", true);
        long id = lobby.create("Restart", daily("20:00"), RESTART);
        Server survival = new Server("survival", true);
        clock.advance(Duration.ofSeconds(1));
        TaskDraft later = RESTART.draft("Restart", null, daily("23:00"));
        lobby.edit(id, later).join();
        clock.advance(Duration.ofSeconds(1));

        TaskChange change = survival.edit(id, RESTART.draft("Evening restart", null, daily("20:00"))).join();

        assertEquals(new TaskChange.ChangedMeanwhile(repository.tasks.get(id)), change);
        assertEquals(later, TaskDraft.of(repository.tasks.get(id)));
        assertEquals(berlin("2026-06-10T23:00"), survival.only().next(), "from now on it knows");
    }

    /** "Off" is right for whatever it has become. "On" is not: nobody here has seen what would run. */
    @Test
    void aTaskAnotherServerChangedCanBeSwitchedOffButNotOn() {
        Server lobby = new Server("lobby", true);
        long id = lobby.create("Restart", daily("20:00"), RESTART);
        Server survival = new Server("survival", true);
        clock.advance(Duration.ofSeconds(1));
        lobby.edit(id, RESTART.draft("Restart", null, daily("23:00"))).join();
        clock.advance(Duration.ofSeconds(1));

        assertInstanceOf(TaskChange.Saved.class, survival.service.setEnabled(id, false).join());
        assertEquals(daily("23:00"), repository.tasks.get(id).plan());
        assertFalse(repository.tasks.get(id).enabled());

        lobby.service.reload().join();
        clock.advance(Duration.ofSeconds(1));
        lobby.edit(id, RESTART.draft("Restart", null, daily("03:00"))).join();
        clock.advance(Duration.ofSeconds(1));
        assertInstanceOf(TaskChange.ChangedMeanwhile.class, survival.service.setEnabled(id, true).join());
        assertFalse(repository.tasks.get(id).enabled());
        assertInstanceOf(TaskChange.Saved.class, survival.service.setEnabled(id, true).join());
    }

    /** A server of a network learns its name from the first player who joins; what it did before was this server, too. */
    @Test
    void whatHappenedBeforeTheNameWasKnownStillCounts() {
        clock.set("2026-06-10T19:00");
        Server server = new Server("server-25565", true);
        long id = server.create("Restart", daily("20:00"), RESTART);
        repository.states.clear();
        server.service.skip(id, "A");

        when(server.network.serverName()).thenReturn("lobby");
        server.pass(Duration.ofSeconds(1));

        assertEquals(berlin("2026-06-11T20:00"), server.only().next());
        assertEquals(berlin("2026-06-11T20:00"), new Server("lobby", true).only().next(), "stored under its name");
    }

    /** The other way round: what the server did under its name yesterday is newer than what it knows since the start. */
    @Test
    void theStateUnderTheNameIsUsedOnceItIsKnown() {
        clock.set("2026-06-10T19:00");
        Server lobby = new Server("lobby", true);
        long id = lobby.create("Restart", daily("20:00"), RESTART);
        lobby.service.skip(id, "A");

        Server again = new Server("server-25565", true);
        assertEquals(berlin("2026-06-10T20:00"), again.only().next());
        when(again.network.serverName()).thenReturn("lobby");
        again.pass(Duration.ofSeconds(1));

        assertEquals(berlin("2026-06-11T20:00"), again.only().next());
    }
}
