package dev.universaladmin.modules.server.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.server.ServerPermissions;
import dev.universaladmin.schedule.TaskOptions;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaintenanceTaskTest {

    /** On every server it closes the network - what {@code /admin maintenance network on} takes. */
    @Test
    void onEveryServerItTakesTheRightToTheNetworksMaintenance() {
        MaintenanceTask maintenance = new MaintenanceTask(RealMessages.load("en_US"));

        assertEquals(List.of(ServerPermissions.MAINTENANCE), maintenance.permissions(TaskOptions.NONE));
        assertEquals(List.of(ServerPermissions.MAINTENANCE_NETWORK), maintenance.permissionsEverywhere(TaskOptions.NONE));
    }
}
