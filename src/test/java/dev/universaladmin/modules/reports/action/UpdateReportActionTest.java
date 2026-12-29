package dev.universaladmin.modules.reports.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportService;
import dev.universaladmin.modules.reports.ReportStatus;
import dev.universaladmin.modules.reports.ReportsSettings;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** The reporter hears about the outcome wherever they are in the network. */
class UpdateReportActionTest {

    @Test
    void theOutcomeReachesAReporterOnAnotherServer() {
        UUID reporter = UUID.randomUUID();
        Report closed = Report.open(reporter, "Steve", UUID.randomUUID(), "Griefer", "griefing", null, null, null, null, null, Instant.now())
                .withId(7).close(ReportStatus.RESOLVED, null, "Mod", null, Instant.now());
        ReportService reports = mock(ReportService.class);
        when(reports.close(eq(7L), eq(ReportStatus.RESOLVED), any(), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(new ReportService.UpdateResult.Updated(closed)));
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(ReportsSettings.NOTIFY_REPORTER)).thenReturn(true);
        TaskScheduler scheduler = mock(TaskScheduler.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());

        NotificationService survival = mock(NotificationService.class);
        UpdateReportAction there = action(reports, settings, survival, scheduler, mock(NetworkService.class));
        NetworkService network = mock(NetworkService.class);
        doAnswer(call -> {
            NetworkMessage message = mock(NetworkMessage.class);
            when(message.get(any(), any())).thenAnswer(
                    get -> call.<java.util.Map<String, String>>getArgument(1).getOrDefault(get.<String>getArgument(0), get.getArgument(1)));
            there.onNetworkMessage(message);
            return null;
        }).when(network).publish(eq(UpdateReportAction.NETWORK_TOPIC), anyMap());
        NotificationService lobby = mock(NotificationService.class);

        action(reports, settings, lobby, scheduler, network)
                .execute(new ActionContext(Actor.console(), Source.COMMAND), new UpdateReportAction.Input(7, null)).join();

        verify(lobby).notifyPlayer(eq(reporter), any());
        verify(survival).notifyPlayer(eq(reporter), any());
        // Whoever reported a nick must not learn who is behind it: neither here nor on a server that still runs an older version.
        verify(network).publish(eq(UpdateReportAction.NETWORK_TOPIC), argThat(sent -> !sent.containsValue("Griefer")));
    }

    @Test
    void theReporterRecognisesTheReportByWhatTheyWrote() {
        assertEquals("griefing", UpdateReportAction.quoted(report("griefing")));
        String sixty = "a".repeat(60);
        assertEquals(sixty, UpdateReportAction.quoted(report(sixty)));
        assertEquals("a".repeat(59) + "...", UpdateReportAction.quoted(report("a".repeat(59) + " and so on")));
        assertEquals("\uD83D\uDE00".repeat(60) + "...", UpdateReportAction.quoted(report("\uD83D\uDE00".repeat(61))), "no half emoji");
    }

    private static Report report(String reason) {
        return Report.open(UUID.randomUUID(), "Steve", UUID.randomUUID(), "Griefer", reason, null, null, null, null, null, Instant.now());
    }

    private static UpdateReportAction action(ReportService reports, SettingsService settings, NotificationService notifications,
            TaskScheduler scheduler, NetworkService network) {
        return new UpdateReportAction(UpdateReportAction.Kind.RESOLVE, reports, settings, notifications, (key, args) -> key.value(),
                scheduler, network);
    }
}
