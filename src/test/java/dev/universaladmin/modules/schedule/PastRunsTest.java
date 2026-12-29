package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** What is remembered about runs, and when staff hears that one failed. */
class PastRunsTest extends ScheduleBench {

    private static final TaskOutcome DONE = TaskOutcome.done(MessageKey.of("test.done"));
    private static final TaskOutcome NOBODY = TaskOutcome.skipped(MessageKey.of("server.task.announcement.nobody-online"));
    private static final TaskOutcome ERROR = TaskOutcome.failed(MessageKey.of("schedule.result.error"));

    // --- The last runs -------------------------------------------------------------------

    @Test
    void theLastTenRunsAreKept() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);

        server.pass(Duration.ofMinutes(12));

        List<PastRun> runs = server.only().state().runs();
        assertEquals(10, runs.size());
        assertEquals(new PastRun(berlin("2026-06-10T12:12"), DONE), runs.getFirst());
        assertEquals(new PastRun(berlin("2026-06-10T12:03"), DONE), runs.getLast());
        assertEquals(runs, new Server("local").only().state().runs(), "after a restart");
    }

    /** "The countdown has begun" and "restarted" are one run. */
    @Test
    void aCountdownIsOneRun() {
        clock.set("2026-06-10T19:44:59");
        Server server = new Server("local");
        long id = server.create("Clean up", daily("20:00"), CLEAN_UP);
        server.pass(Duration.ofMinutes(1));
        Instant began = berlin("2026-06-10T19:45");
        assertEquals(List.of(new PastRun(began, DONE)), server.only().state().runs());

        TaskOutcome removed = TaskOutcome.done(MessageKey.of("test.removed"), 12);
        server.operations.last.finished(removed);
        assertEquals(List.of(new PastRun(began, removed)), server.only().state().runs());

        clock.set("2026-06-11T19:44:59");
        server.pass(Duration.ofMinutes(1));
        server.service.skip(id, "Admin");
        assertEquals(List.of(TaskOutcome.skipped(MessageKey.of("schedule.result.called-off"), "Admin"), removed),
                server.only().state().runs().stream().map(PastRun::outcome).toList());
    }

    @Test
    void aNightWithoutPlayersIsOneLine() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        server.pass(Duration.ofMinutes(2));
        server.operations.skip = Optional.of(NOBODY);

        server.pass(Duration.ofHours(5));

        assertEquals(List.of(new PastRun(berlin("2026-06-10T17:02"), NOBODY), new PastRun(berlin("2026-06-10T12:02"), DONE),
                new PastRun(berlin("2026-06-10T12:01"), DONE)), server.only().state().runs());
    }

    // --- Failures ------------------------------------------------------------------------

    @Test
    void staffHearsOnceAnHourOfATaskThatKeepsFailing() {
        Server server = new Server("local");
        server.create("Broken", new SchedulePlan.Every(1), new What("broken", 0));

        server.pass(Duration.ofMinutes(30));
        verify(server.operations.host).tellFailure(server.only().task(), ERROR);

        server.pass(Duration.ofMinutes(30));
        verify(server.operations.host, times(2)).tellFailure(server.only().task(), ERROR);
    }

    @Test
    void whoRepairsATaskHearsIfItFailsAgain() {
        Server server = new Server("local");
        long id = server.create("Broken", new SchedulePlan.Every(1), new What("broken", 0));
        server.pass(Duration.ofMinutes(2));

        server.service.edit(id, new What("broken", 5).draft("Broken", null, new SchedulePlan.Every(1))).join();
        server.pass(Duration.ofMinutes(2));

        verify(server.operations.host, times(2)).tellFailure(any(), eq(ERROR));
    }

    @Test
    void everyNightThatFailsIsTold() {
        Server server = new Server("local");
        server.create("Broken", daily("20:00"), new What("broken", 0));

        for (int day = 10; day < 13; day++) {
            clock.set("2026-06-" + day + "T19:59:59");
            server.pass(Duration.ofMinutes(1));
        }

        verify(server.operations.host, times(3)).tellFailure(server.only().task(), ERROR);
    }

    /** Whoever clicked "run now" reads why it failed as the answer. */
    @Test
    void whoStartsATaskGetsTheAnswerThemselves() {
        Server server = new Server("local");
        long id = server.create("Broken", daily("20:00"), new What("broken", 0));

        assertEquals(ERROR, server.service.run(id, null).join());

        verify(server.operations.host, never()).tellFailure(any(), any());
        assertEquals(List.of(new PastRun(clock.now, ERROR)), server.only().state().runs());
    }

    /** Nobody waits for the end of a countdown, by hand or not. */
    @Test
    void whatFailsAfterItsCountdownIsTold() {
        Server server = new Server("local");
        long id = server.create("Clean up", daily("04:00"), CLEAN_UP);
        server.service.run(id, null).join();
        verify(server.operations.host, never()).tellFailure(any(), any());

        server.operations.last.finished(ERROR);

        verify(server.operations.host).tellFailure(server.only().task(), ERROR);
    }

    @Test
    void whatIsDoneOrLeftOutIsNoFailure() {
        Server server = new Server("local");
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        server.pass(Duration.ofMinutes(2));
        server.operations.skip = Optional.of(NOBODY);
        server.pass(Duration.ofMinutes(2));

        verify(server.operations.host, never()).tellFailure(any(), any());
    }
}
