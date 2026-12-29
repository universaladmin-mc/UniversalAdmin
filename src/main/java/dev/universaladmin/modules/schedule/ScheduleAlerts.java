package dev.universaladmin.modules.schedule;

import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import org.bukkit.Material;

/** What staff hear of the schedule without having asked, with a switch in {@code /admin alerts}. */
final class ScheduleAlerts {

    /** A restart or the like is coming, with the buttons to put it off - or a task failed. */
    static final AlertKind TASKS = CoreAlert.of("scheduled-tasks", SchedulePermissions.MANAGE, Material.DAYLIGHT_DETECTOR);

    private ScheduleAlerts() {
    }
}
