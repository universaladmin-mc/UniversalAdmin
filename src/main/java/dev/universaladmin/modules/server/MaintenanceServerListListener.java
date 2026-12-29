package dev.universaladmin.modules.server;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Puts {@link MaintenanceServerListEntry} into what the server answers to a
 * server list. Early, so that a plugin which takes care of the server list
 * has the last word on its text. Called on a network thread.
 */
public final class MaintenanceServerListListener implements Listener {

    /**
     * A protocol no game speaks: it then shows the name of the version where
     * the player count is. Joining works all the same.
     */
    private static final int NOBODYS_PROTOCOL = 1;

    private final MaintenanceServerListEntry maintenance;

    public MaintenanceServerListListener(MaintenanceServerListEntry maintenance) {
        this.maintenance = maintenance;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPing(PaperServerListPingEvent event) {
        maintenance.current().ifPresent(entry -> {
            event.motd(entry.text());
            event.setVersion(entry.insteadOfCount());
            event.setProtocolVersion(NOBODYS_PROTOCOL);
        });
    }
}
