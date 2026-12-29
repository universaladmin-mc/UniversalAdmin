package dev.universaladmin.modules.reports.action;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.reports.ReportsAlerts;
import dev.universaladmin.modules.reports.ReportsSettings;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** A report from another server of the network, whose name is the real one: this server knows who may read it. */
class ReportAlertTest {

    private final NickedPlayer server = new NickedPlayer();
    private final NotificationService notifications = mock(NotificationService.class);

    @AfterEach
    void close() {
        server.close();
    }

    private String readBy(Player reader, Map<String, String> payload) {
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(ReportsSettings.NOTIFY_SOUND)).thenReturn(false);
        server.bukkit.when(Bukkit::getConsoleSender).thenReturn(mock(ConsoleCommandSender.class));
        new CreateReportAction(null, settings, notifications, RealMessages.load("en_US"), new ImmediateScheduler(), null, null)
                .onNetworkMessage(new NetworkMessage(CreateReportAction.NETWORK_TOPIC, "lobby", payload, Instant.now()));
        ArgumentCaptor<Notification> alert = ArgumentCaptor.forClass(Notification.class);
        verify(notifications).notifyStaff(eq(ReportsAlerts.NEW), alert.capture());
        return alert.getValue().personal().apply(reader);
    }

    private Map<String, String> report(UUID reporter, String reporterName, UUID target, String targetName) {
        return Map.of("id", "7", "reporter", reporterName, "reporter-id", reporter.toString(), "target", targetName, "target-id",
                target.toString(), "reason", "sings");
    }

    @Test
    void whoeverMayNotKnowReadsTheNickOfTheReportedPlayer() {
        String alert = readBy(server.aide, report(UUID.randomUUID(), "Steve", server.id, REAL));

        assertTrue(alert.contains(NICK) && alert.contains("Steve") && !alert.contains(REAL), alert);
    }

    @Test
    void andTheNickOfTheReporter() {
        String alert = readBy(server.aide, report(server.id, REAL, UUID.randomUUID(), "Steve"));

        assertTrue(alert.contains(NICK) && !alert.contains(REAL), alert);
    }

    @Test
    void whoeverMayKnowReadsTheRealName() {
        assertTrue(readBy(server.lead, report(server.id, REAL, UUID.randomUUID(), "Steve")).contains(REAL));
    }

    /** During an update of a network, server by server. */
    @Test
    void aServerThatIsNotUpdatedYetDoesNotSayWhoseNamesTheyAre() {
        String alert = readBy(server.aide, Map.of("id", "7", "reporter", "Alex", "target", "Steve", "reason", "sings"));

        assertTrue(alert.contains("Alex") && alert.contains("Steve"), alert);
    }
}
