package dev.universaladmin.modules.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** An alert is worth reading: not one with every garbage collection, but again when the problem is still there later. */
class PerformanceAlertsTest {

    private static final Instant START = Instant.parse("2026-01-01T12:00:00Z");

    private final NotificationService notifications = mock(NotificationService.class);
    private final StaffAlerts alerts = mock(StaffAlerts.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final List<String> console = new ArrayList<>();
    private PerformanceSamplingService sampling;

    @BeforeEach
    void setUp() {
        when(settings.get(PerformanceSettings.ALERT_COOLDOWN)).thenReturn(Duration.ofMinutes(5));
        when(settings.get(PerformanceSettings.ALERT_TPS_THRESHOLD)).thenReturn(18.0);
        when(settings.get(PerformanceSettings.ALERT_MSPT_THRESHOLD_MS)).thenReturn(50.0);
        when(settings.get(PerformanceSettings.ALERT_MEMORY_THRESHOLD_PERCENT)).thenReturn(90.0);
        when(alerts.receivers(PerformanceAlerts.SLOW)).thenReturn(List.of(mock(Player.class)));
        Logger logger = Logger.getAnonymousLogger();
        logger.setFilter(line -> !console.add(line.getMessage()));
        sampling = new PerformanceSamplingService(() -> null, notifications, alerts, RealMessages.load("en_US"), settings, logger);
    }

    @Test
    void aValueSwingingAroundTheThresholdAlertsOncePerCooldown() {
        for (int second = 0; second < 240; second += 10) {
            sampling.checkAlerts(memory(second, 95));
            sampling.checkAlerts(memory(second + 5, 60));
        }

        verifyAlerts(1);
    }

    @Test
    void aProblemThatStaysIsReportedAgainAfterTheCooldown() {
        sampling.checkAlerts(memory(0, 95));
        sampling.checkAlerts(memory(299, 95));
        verifyAlerts(1);

        sampling.checkAlerts(memory(300, 95));
        verifyAlerts(2);
    }

    @Test
    void eachKindOfAlertHasItsOwnCooldown() {
        sampling.checkAlerts(memory(0, 95));
        sampling.checkAlerts(new PerformanceSnapshot(12, 12, 12, 80, 10, 100, 1, 1, 1, 1, Duration.ZERO, START.plusSeconds(5)));

        verifyAlerts(3);
    }

    /** Nobody online, or everybody has switched it off: once per cooldown as well. */
    @Test
    void whatNobodyReceivesGoesToTheConsole() {
        sampling.checkAlerts(memory(0, 95));
        assertEquals(List.of(), console);

        when(alerts.receivers(PerformanceAlerts.SLOW)).thenReturn(List.of());
        sampling.checkAlerts(memory(300, 96));
        sampling.checkAlerts(memory(310, 97));
        assertEquals(List.of("Performance alert: memory usage reached 96.0% (threshold 90.0%)."), console);
    }

    private void verifyAlerts(int count) {
        verify(notifications, times(count)).notifyStaff(eq(PerformanceAlerts.SLOW), any());
    }

    private static PerformanceSnapshot memory(int second, int percent) {
        return new PerformanceSnapshot(20, 20, 20, 10, percent, 100, 1, 1, 1, 1, Duration.ZERO, START.plusSeconds(second));
    }
}
