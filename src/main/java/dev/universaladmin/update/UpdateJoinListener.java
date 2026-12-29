package dev.universaladmin.update;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.StaffAlerts;
import java.util.List;
import java.util.function.Supplier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/**
 * Tells staff who join while an update is pending - the periodic check only
 * reaches whoever is online at that moment. A few seconds after the join,
 * so the notice is not lost among the join messages.
 */
public final class UpdateJoinListener implements Listener {

    private static final long DELAY_TICKS = 60;

    private final Plugin plugin;
    private final Supplier<UpdateCheckService> service;
    private final StaffAlerts alerts;
    private final AlertKind alert;
    private final MessageService messages;

    /** @param service the running update check, {@code null} while there is none */
    public UpdateJoinListener(Plugin plugin, Supplier<UpdateCheckService> service, StaffAlerts alerts, AlertKind alert,
            MessageService messages) {
        this.plugin = plugin;
        this.service = service;
        this.alerts = alerts;
        this.alert = alert;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!alerts.wants(player, alert)) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            UpdateCheckService checks = service.get();
            if (checks == null || !player.isOnline()) {
                return;
            }
            List<String> notices = LocaleScope.call(messages.localeOf(player), checks::pendingNotices);
            notices.forEach(notice -> player.sendMessage(ComponentMessages.render(notice)));
        }, DELAY_TICKS);
    }
}
