package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tasks that are changed, switched off or deleted while something is going on - or by two people at once. */
class ChangeDuringCountdownTest extends ScheduleBench {

    private static final Instant TONIGHT = berlin("2026-06-10T20:00");

    private Server server;
    private long id;

    /** 19:50, ten minutes before the restart: its countdown began five minutes ago. */
    @BeforeEach
    void countdown() {
        clock.set("2026-06-10T19:44:59");
        server = new Server("local");
        id = server.create("Restart", daily("20:00"), RESTART);
        server.pass(Duration.ofMinutes(5));
        assertEquals(TONIGHT, server.only().dueAt());
    }

    @Test
    void otherWarningsAreForTonightAlready() {
        server.edit(id, new What("restart", 300).draft("Restart", null, daily("20:00"))).join();

        assertEquals(List.of(Optional.of(LocalTime.of(20, 0))), server.operations.cancelled, "players hear when it is now");
        assertEquals(TONIGHT, server.only().next());
        assertEquals("schedule.result.changed", server.only().state().outcome().key().value());

        server.pass(Duration.ofMinutes(8));
        assertEquals(2, server.operations.starts.size());
        assertEquals(berlin("2026-06-10T19:55"), server.operations.starts.getLast().at());
        assertEquals(TONIGHT, server.only().dueAt());
    }

    @Test
    void longerWarningsBeginAtOnce() {
        server.edit(id, new What("restart", 1800).draft("Restart", null, daily("20:00"))).join();
        server.pass(Duration.ofSeconds(1));

        assertEquals(2, server.operations.starts.size());
        assertEquals(TONIGHT, server.only().dueAt());
    }

    @Test
    void anotherTimeTonightIsAnnounced() {
        server.edit(id, RESTART.draft("Restart", null, daily("21:00"))).join();

        assertEquals(List.of(Optional.of(LocalTime.of(21, 0))), server.operations.cancelled);
        assertEquals(berlin("2026-06-10T21:00"), server.only().next());
    }

    /** Skipped is skipped: a new text or warning afterwards does not bring the run back. */
    @Test
    void aSkippedRunStaysSkippedWhenTheTaskIsChanged() {
        server.service.skip(id, "A");
        server.edit(id, new What("restart", 300).draft("Restart", null, daily("20:00"))).join();

        assertEquals(berlin("2026-06-11T20:00"), server.only().next());
    }

    @Test
    void offAndOnAgainIsStillTonight() {
        server.service.setEnabled(id, false).join();
        assertEquals(List.of(Optional.empty()), server.operations.cancelled);
        server.service.setEnabled(id, true).join();
        server.pass(Duration.ofSeconds(1));

        assertEquals(TONIGHT, server.only().dueAt());
        assertEquals(Duration.ofMinutes(10), server.operations.starts.getLast().remaining());
    }

    @Test
    void switchingOffStopsTheCountdownBeforeTheDatabaseAnswers() {
        repository.waiting = new ArrayList<>();
        CompletableFuture<?> off = server.service.setEnabled(id, false);

        assertEquals(1, server.operations.cancelled.size());
        server.pass(Duration.ofMinutes(9));
        assertFalse(off.isDone());
        assertEquals(1, server.operations.starts.size(), "nothing begins in the meantime");

        repository.answer();
        assertTrue(off.isDone());
        assertFalse(server.only().task().enabled());
    }

    @Test
    void deletingStopsTheCountdownBeforeTheDatabaseAnswers() {
        repository.waiting = new ArrayList<>();
        CompletableFuture<Void> deleted = server.service.delete(id);

        assertEquals(1, server.operations.cancelled.size());
        server.pass(Duration.ofMinutes(9));
        assertEquals(1, server.operations.starts.size());

        repository.answer();
        assertTrue(deleted.isDone());
        assertTrue(server.service.tasks().isEmpty());
    }

    /** What staff stopped does not come back because the database is away - but tomorrow the task is still there. */
    @Test
    void aFailedDeletionOnlyCostsTonight() {
        repository.broken = true;

        assertThrows(CompletionException.class, () -> server.service.delete(id).join());
        server.pass(Duration.ofMinutes(15));

        assertEquals(1, server.operations.starts.size());
        assertEquals(berlin("2026-06-11T20:00"), server.only().next());
    }

    @Test
    void aSecondChangeIsMadeToWhatTheFirstOneLeft() {
        repository.waiting = new ArrayList<>();
        CompletableFuture<?> edited = server.edit(id, RESTART.draft("Restart", null, new SchedulePlan.Every(60)));
        CompletableFuture<?> off = server.service.setEnabled(id, false);
        repository.answer();

        assertTrue(edited.isDone() && off.isDone());
        assertEquals(new SchedulePlan.Every(60), server.only().task().plan());
        assertFalse(server.only().task().enabled());
        assertEquals(server.only().task(), repository.tasks.get(id));
    }

    /** Both had the form open, and the database has not answered the first one yet. */
    @Test
    void aSecondFormWithTheOldValuesChangesNothing() {
        repository.waiting = new ArrayList<>();
        TaskDraft shown = TaskDraft.of(server.only().task());
        server.service.edit(id, shown, RESTART.draft("Restart", null, daily("21:00")));
        CompletableFuture<TaskChange> second = server.service.edit(id, shown, RESTART.draft("Evening restart", null, daily("20:00")));
        repository.answer();

        assertEquals(new TaskChange.ChangedMeanwhile(server.only().task()), second.join());
        assertEquals(daily("21:00"), repository.tasks.get(id).plan());
        assertEquals("Restart", repository.tasks.get(id).name());
    }

    @Test
    void aFailedChangeDoesNotBlockTheNextOne() {
        repository.broken = true;
        assertThrows(CompletionException.class, () -> server.service.setEnabled(id, false).join());
        repository.broken = false;

        assertInstanceOf(TaskChange.Saved.class, server.service.setEnabled(id, false).join());
        assertFalse(server.only().task().enabled());
    }

    @Test
    void aTaskDeletedElsewhereIsNotChangedAnyMore() {
        repository.tasks.clear();

        assertEquals(new TaskChange.Gone(), server.service.setEnabled(id, false).join());
        assertTrue(server.service.tasks().isEmpty());
        assertTrue(repository.tasks.isEmpty());
        assertEquals(new TaskChange.Gone(), server.edit(id, RESTART.draft("Restart", null, daily("20:00"))).join());
    }

    /** "Run now" at 19:50 overlaps the countdown of the planned restart; whoever calls it off does not want the other one. */
    @Test
    void aRunByHandThatIsCalledOffTakesThePlannedOneWithIt() {
        for (boolean elsewhere : new boolean[] {false, true}) {
            repository.tasks.clear();
            repository.states.clear();
            clock.set("2026-06-10T19:40");
            Server fresh = new Server("local");
            long restart = fresh.create("Restart", daily("20:00"), RESTART);
            fresh.service.run(restart, null).join();
            fresh.pass(Duration.ofMinutes(10));

            if (elsewhere) { // /admin server cancel
                fresh.operations.last.finished(TaskOutcome.skipped(MessageKey.of("server.task.countdown-cancelled")));
            } else {
                assertEquals(Optional.of(berlin("2026-06-10T19:55")), fresh.service.skip(restart, "A"));
            }
            fresh.pass(Duration.ofMinutes(5));

            assertEquals(1, fresh.operations.starts.size());
            assertEquals(berlin("2026-06-11T20:00"), fresh.only().next());
        }
    }

    /** An extension that is reloaded in the evening does not cost the night. */
    @Test
    void aKindThatIsReloadedGoesOnWithTheCountdown() {
        server.operations.kinds.unregister(Key.of("test", "restart"));
        server.pass(Duration.ofSeconds(2));
        assertEquals("schedule.result.kind-gone", server.only().state().outcome().key().value());

        server.operations.kinds.register(new Kind("restart", server.operations));
        server.pass(Duration.ofSeconds(2));

        assertEquals(TONIGHT, server.only().dueAt());
    }
}
