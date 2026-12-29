package dev.universaladmin.modules.performance;

import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import org.bukkit.Material;

/** What staff hear of the server's performance without having asked, with a switch in {@code /admin alerts}. */
public final class PerformanceAlerts {

    /** Too many ticks lost, ticks that take too long, or too little memory left. */
    public static final AlertKind SLOW = CoreAlert.of("performance", PerformancePermissions.VIEW, Material.REDSTONE_TORCH);

    private PerformanceAlerts() {
    }
}
