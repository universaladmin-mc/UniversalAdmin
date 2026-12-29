package dev.universaladmin.modules.server.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.server.ServerLifecycleService;
import dev.universaladmin.modules.server.ServerLifecycleService.CountdownListener;
import dev.universaladmin.modules.server.ServerLifecycleService.PendingAction;
import dev.universaladmin.schedule.RecordedStart;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

class ShutdownTaskTest {

    @TempDir
    private Path folder;
    private final MessageService messages = RealMessages.load("en_US");
    private final ServerLifecycleService lifecycle = mock(ServerLifecycleService.class);
    private ShutdownTask restart;
    private ShutdownTask stop;

    @BeforeEach
    void setUp() {
        restart = ShutdownTask.restart(messages, lifecycle, new RestartScript(folder));
        stop = ShutdownTask.stop(messages, lifecycle, new RestartScript(folder));
        when(lifecycle.schedule(any(), any(), any(), any(), any())).thenReturn(true);
    }

    @Test
    void theCountdownIsAsLongAsTheFirstWarning() {
        assertEquals(Duration.ofMinutes(15), restart.lead(restart.usual()));
        assertEquals(Duration.ofMinutes(15), restart.lead(warnings("10s, 15m, 1m")));
        assertEquals(Duration.ZERO, restart.lead(warnings("")));
        // Nothing the form lets through, but the database is just a file.
        assertEquals(Duration.ZERO, restart.lead(warnings("soon")));
        assertTrue(restart.check(warnings("soon")).isPresent());
        assertTrue(restart.check(warnings("")).isEmpty());
    }

    @Test
    void whatItDoesInWords() {
        assertEquals("Restart, with warnings 15 min, 5 min, 1 min and 10 s before", restart.summary(restart.usual()));
        assertEquals("Server ohne Vorwarnung stoppen", LocaleScope.call("de_DE", () -> stop.summary(warnings(""))));
    }

    /** The countdown of a one-minute warning begins a moment after the mark - staff must still get the buttons. */
    @Test
    void staffHearOfARestartAMinuteAheadOnce() {
        RecordedStart start = new RecordedStart(warnings("60s, 30s, 10s"), Duration.ofMillis(59_900));
        CountdownListener countdown = start(restart, PendingAction.RESTART, start);

        countdown.warned(60);
        countdown.warned(30);

        assertEquals(List.of(Duration.ofMillis(59_900)), start.staffMessages);
    }

    @Test
    void staffHearOfEveryWarningThatLeavesTimeToReact() {
        RecordedStart start = new RecordedStart(warnings("15m, 5m, 1m, 10s"), Duration.ofMillis(899_900));
        CountdownListener countdown = start(stop, PendingAction.SHUTDOWN, start);

        List.of(900, 300, 60, 10).forEach(countdown::warned);

        assertEquals(List.of(Duration.ofMillis(899_900), Duration.ofMinutes(5), Duration.ofMinutes(1)), start.staffMessages);
    }

    @Test
    void aCountdownCancelledElsewhereIsReported() {
        RecordedStart start = new RecordedStart(warnings("1m"), Duration.ofMinutes(1));

        start(restart, PendingAction.RESTART, start).cancelled();

        assertEquals("server.task.countdown-cancelled", start.finished.getFirst().key().value());
        assertEquals(TaskOutcome.Status.SKIPPED, start.finished.getFirst().status());
    }

    @Test
    @SuppressWarnings("unchecked")
    void postponedItTellsEveryoneTheNewTimeInTheirLanguage() {
        TaskRun run = restart.start(new RecordedStart(warnings("1m"), Duration.ofMinutes(1)));
        assertEquals("countdown started, restart at 04:00", run.outcome().join().text(messages));

        run.countdown().cancel(LocalTime.of(4, 30));

        ArgumentCaptor<Supplier<String>> notice = ArgumentCaptor.forClass(Supplier.class);
        verify(lifecycle).cancel(notice.capture());
        assertEquals("<yellow>Der Neustart wurde auf <white>04:30</white> verschoben.", LocaleScope.call("de_DE", notice.getValue()));

        run.countdown().cancel(null);
        verify(lifecycle).cancel();
    }

    /** Somebody changed its warnings during the countdown. */
    @Test
    @SuppressWarnings("unchecked")
    void atTheSameTimeAsBeforeItIsNotCalledMoved() {
        restart.start(new RecordedStart(warnings("1m"), Duration.ofMinutes(1))).countdown().cancel(LocalTime.of(4, 0));

        ArgumentCaptor<Supplier<String>> notice = ArgumentCaptor.forClass(Supplier.class);
        verify(lifecycle).cancel(notice.capture());
        assertEquals("<yellow>The restart is still at <white>04:00</white>.", notice.getValue().get());
    }

    @Test
    void anotherCountdownIsNotReplaced() {
        when(lifecycle.schedule(any(), any(), any(), any(), any())).thenReturn(false);

        TaskRun run = restart.start(new RecordedStart(warnings("1m"), Duration.ofMinutes(1)));

        assertEquals(TaskOutcome.Status.FAILED, run.outcome().join().status());
        assertEquals(null, run.countdown());
    }

    private CountdownListener start(ShutdownTask task, PendingAction action, RecordedStart start) {
        task.start(start);
        ArgumentCaptor<CountdownListener> listener = ArgumentCaptor.forClass(CountdownListener.class);
        verify(lifecycle).schedule(eq(action), eq("Task"), eq(start.remaining()),
                eq(Warnings.parse(start.options().text("warnings")).orElseThrow()), listener.capture());
        return listener.getValue();
    }

    private static TaskOptions warnings(String typed) {
        return TaskOptions.NONE.with("warnings", typed);
    }
}
