package dev.universaladmin.modules.server.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.server.ServerLifecycleService;
import dev.universaladmin.modules.server.ServerLifecycleService.CountdownListener;
import dev.universaladmin.modules.server.ServerLifecycleService.PendingAction;
import dev.universaladmin.modules.server.ServerSettings;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** A restart in five minutes: when players hear of it, and what whoever started it reads. */
class StopInActionTest {

    private static final List<Integer> CONFIGURED = List.of(60, 30, 10, 5, 4, 3, 2, 1);

    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    private final ServerLifecycleService lifecycle = mock(ServerLifecycleService.class);
    private final SettingsService settings = mock(SettingsService.class);

    @BeforeEach
    void setUp() {
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());
        when(settings.get(ServerSettings.COUNTDOWN_BROADCAST_STEPS)).thenReturn(List.of("60", " 30 ", "10"));
    }

    @Test
    void playersHearOfItAtOnceAndThenAtTheUsualTimes() {
        assertEquals(List.of(1, 2, 3, 4, 5, 10, 30, 60, 120, 300, 600),
                List.copyOf(StopInAction.warnings(Duration.ofMinutes(10), CONFIGURED)));
        assertEquals(List.of(1, 2, 3, 4, 5, 10, 30, 45), List.copyOf(StopInAction.warnings(Duration.ofSeconds(45), CONFIGURED)));
    }

    @Test
    void atOnceNobodyIsWarned() {
        assertEquals(List.of(0), List.copyOf(StopInAction.warnings(Duration.ZERO, CONFIGURED)));
    }

    @Test
    void theResultSaysWhen() {
        when(lifecycle.schedule(eq(PendingAction.RESTART), eq("Update"), any(), any(), any())).thenReturn(true);

        ActionResult.Success<Void> later = assertInstanceOf(ActionResult.Success.class, restart(new StopRequest(Duration.ofMinutes(5), "Update")));
        assertEquals("server.result.restart-in", later.messageKey().value());
        assertEquals(List.of("5m"), later.messageArgs());
        ActionResult.Success<Void> now = assertInstanceOf(ActionResult.Success.class, restart(new StopRequest(Duration.ZERO, "Update")));
        assertEquals("server.result.restart-now", now.messageKey().value());
    }

    /** Once, below the first "Restart in 5 minutes" - and only if whoever wrote it said so. */
    @Test
    void playersReadTheReasonOnlyIfTheyAreMeantTo() {
        when(lifecycle.schedule(any(), any(), any(), any(), any())).thenReturn(true);
        ArgumentCaptor<CountdownListener> countdown = ArgumentCaptor.forClass(CountdownListener.class);
        restart(new StopRequest(Duration.ofMinutes(5), "Update", false));
        restart(new StopRequest(Duration.ofMinutes(5), null, true));
        restart(new StopRequest(Duration.ofMinutes(5), "Update to <1.21.11>", true));
        verify(lifecycle, times(3)).schedule(any(), any(), any(), any(), countdown.capture());

        countdown.getAllValues().get(0).warned(300);
        countdown.getAllValues().get(1).warned(300);
        verify(lifecycle, never()).broadcast(any());

        countdown.getAllValues().get(2).warned(300);
        countdown.getAllValues().get(2).warned(60);
        ArgumentCaptor<Supplier<String>> said = ArgumentCaptor.captor();
        verify(lifecycle).broadcast(said.capture());
        assertEquals("Reason: Update to <1.21.11>",
                PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(said.getValue().get())));
    }

    @Test
    void aSecondCountdownIsRefused() {
        ActionResult.Failure<Void> refused = assertInstanceOf(ActionResult.Failure.class, restart(new StopRequest(Duration.ZERO, null)));
        assertEquals("server.action.already-pending", refused.messageKey().value());
    }

    @Test
    void nothingBeyondADayAndNothingInThePast() {
        assertTrue(new StopRequest(Duration.ofDays(1), null).possible());
        assertFalse(new StopRequest(Duration.ofDays(1).plusSeconds(1), null).possible());
        assertFalse(new StopRequest(Duration.ofSeconds(-1), null).possible());
    }

    private ActionResult<Void> restart(StopRequest request) {
        return StopInAction.restart(scheduler, lifecycle, settings, RealMessages.load("en_US")).execute(null, request).join();
    }
}
