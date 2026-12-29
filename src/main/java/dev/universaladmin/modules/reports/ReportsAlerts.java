package dev.universaladmin.modules.reports;

import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import org.bukkit.Material;

/** What staff hear of reports without having asked, each with a switch in {@code /admin alerts}. */
public final class ReportsAlerts {

    /** A new one, with its sound. */
    public static final AlertKind NEW = CoreAlert.of("reports", ReportsPermissions.VIEW, Material.BELL);
    /** How many are waiting, after joining. */
    public static final AlertKind WAITING = CoreAlert.of("open-reports", ReportsPermissions.VIEW, Material.CLOCK);

    private ReportsAlerts() {
    }
}
