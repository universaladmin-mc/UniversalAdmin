package dev.universaladmin.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** Who gets which alert: whoever has its permission and did not switch it off. */
class DefaultStaffAlertsTest {

    private static final PermissionNode VIEW = PermissionNode.core("reports.view");
    private static final AlertKind REPORTS = CoreAlert.of("reports", VIEW, Material.BELL);
    private static final AlertKind TICKETS = new AlertKind(Key.of("tickets", "new"), PermissionNode.of("tickets.view"),
            MessageKey.of("tickets.alert.name"), MessageKey.of("tickets.alert.description"), Material.PAPER);

    private final ServiceRegistry services = new ServiceRegistry();
    private final StaffAlerts alerts = new DefaultStaffAlerts(services);

    private static Player player(PermissionNode... permissions) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.locale()).thenReturn(Locale.US);
        for (PermissionNode permission : permissions) {
            when(player.hasPermission(permission.value())).thenReturn(true);
        }
        return player;
    }

    /** As before there were switches - also without the module that remembers them. */
    @Test
    void everythingIsOnUntilSomebodySwitchesItOff() {
        Player mod = player(VIEW);

        assertTrue(alerts.wants(mod, REPORTS));
        assertFalse(alerts.wants(player(), REPORTS));

        services.register(AlertChoices.class, (id, kind) -> id.equals(mod.getUniqueId()) && kind.equals(REPORTS.id()));
        assertFalse(alerts.wants(mod, REPORTS));
        assertTrue(alerts.wants(player(VIEW), REPORTS));
    }

    @Test
    void anAlertReachesWhoWantsItAndAMessageToAPermissionReachesEverybodyWithIt() {
        Player wants = player(VIEW);
        Player quiet = player(VIEW);
        Player nobody = player();
        services.register(AlertChoices.class, (id, kind) -> id.equals(quiet.getUniqueId()));
        NotificationService notifications = new InGameNotificationService(new dev.universaladmin.gui.StatusToggleRegistry(),
                RealMessages.load("en_US"), alerts);
        Notification report = Notification.localized(() -> "A new report");

        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(wants, quiet, nobody));

            notifications.notifyStaff(REPORTS, report);
            verify(wants).sendMessage(any(Component.class));
            verify(quiet, never()).sendMessage(any(Component.class));

            notifications.notifyStaff(VIEW, report);
            verify(quiet).sendMessage(any(Component.class));
            verify(nobody, never()).sendMessage(any(Component.class));
        }
    }

    @Test
    void theOwnKindsComeFirstAndEachIdIsThereOnce() {
        alerts.register(TICKETS);
        alerts.register(REPORTS);

        assertEquals(List.of(REPORTS, TICKETS), alerts.kinds());
        assertThrows(IllegalArgumentException.class, () -> alerts.register(CoreAlert.of("reports", VIEW, Material.STONE)));

        alerts.unregister(TICKETS);
        assertEquals(List.of(REPORTS), alerts.kinds());
    }
}
