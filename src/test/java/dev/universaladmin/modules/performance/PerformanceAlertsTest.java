package dev.universaladmin.modules.performance;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** An alert is worth reading: not one with every garbage collection, but again when the problem is still there later. */
class PerformanceAlertsTest {

    private static final Instant START = Instant.parse("2026-01-01T12:00:00Z");

    private final NotificationService notifications = mock(NotificationService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private PerformanceSamplingService sampling;

    @BeforeEach
    void setUp() {
        when(settings.get(PerformanceSettings.ALERT_COOLDOWN)).thenReturn(Duration.ofMinutes(5));
        when(settings.get(PerformanceSettings.ALERT_TPS_THRESHOLD)).thenReturn(18.0);
        when(settings.get(PerformanceSettings.ALERT_MSPT_THRESHOLD_MS)).thenReturn(50.0);
        when(settings.get(PerformanceSettings.ALERT_MEMORY_THRESHOLD_PERCENT)).thenReturn(90.0);
        sampling = new PerformanceSamplingService(() -> null, notifications, RealMessages.load("en_US"), settings, Logger.getAnonymousLogger());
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

    private void verifyAlerts(int count) {
        verify(notifications, times(count)).notifyStaff(eq(PerformanceSamplingService.ALERT), any());
    }

    private static PerformanceSnapshot memory(int second, int percent) {
        return new PerformanceSnapshot(20, 20, 20, 10, percent, 100, 1, 1, 1, 1, Duration.ZERO, START.plusSeconds(second));
    }
}
