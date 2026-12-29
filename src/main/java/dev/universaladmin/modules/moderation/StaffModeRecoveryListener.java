package dev.universaladmin.modules.moderation;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Staff mode across leaving and joining. Whoever leaves gets their own
 * inventory back before Minecraft saves it. If the joining player has a
 * pending staff-mode snapshot (server crashed mid-session, see {@code
 * StaffModeService} class javadoc for why that's the only way one can
 * exist), restore it immediately and tell them. Pure event-to-service-call
 * translation.
 */
public final class StaffModeRecoveryListener implements Listener {

    private final StaffModeService staffModeService;
    private final StaffToolItems toolItems;
    private final MessageService messages;

    public StaffModeRecoveryListener(StaffModeService staffModeService, StaffToolItems toolItems, MessageService messages) {
        this.staffModeService = staffModeService;
        this.toolItems = toolItems;
        this.messages = messages;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // The snapshot takes a moment to load - nobody gets to drop the tools a crash left them until then.
        toolItems.takeFrom(player);
        staffModeService.recover(player.getUniqueId()).thenAccept(outcome -> {
            if (outcome == StaffModeService.RecoveryOutcome.RECOVERED) {
                player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("moderation.enforcement.staffmode-recovered"))));
            }
        });
    }

    /** First of all - plugins that store inventories on quit must see the player's own. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        staffModeService.leave(event.getPlayer());
    }
}
