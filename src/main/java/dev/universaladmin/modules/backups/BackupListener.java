package dev.universaladmin.modules.backups;

import dev.universaladmin.core.PlayerNames;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/**
 * Backups on death, quit, join and world change. Every inventory is copied
 * at the lowest priority - before a grave, lobby or per-world-inventory
 * plugin empties or replaces it in the same event.
 */
final class BackupListener implements Listener {

    private final BackupTaker taker;
    private final RestoreService restores;
    /** Copies of a death whose event other plugins still decide about. */
    private final Map<UUID, InventoryCapture> dying = new HashMap<>();
    /** Where a player changing worlds came from. */
    private final Map<UUID, Location> leaving = new HashMap<>();

    BackupListener(BackupTaker taker, RestoreService restores) {
        this.taker = taker;
        this.restores = restores;
    }

    // --- Death ------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDying(PlayerDeathEvent event) {
        dying.remove(event.getEntity().getUniqueId());
        taker.copy(event.getEntity(), BackupCause.DEATH, null)
                .ifPresent(capture -> dying.put(capture.playerId(), capture));
    }

    /** Last of all: now it is certain that they die, what the message says and what became of the items. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        InventoryCapture capture = dying.remove(event.getEntity().getUniqueId());
        if (capture == null || event.isCancelled()) {
            return;
        }
        DeathDrops drops = event.getKeepInventory() ? DeathDrops.KEPT
                : event.getDrops().isEmpty() && !capture.carriesNothing() ? DeathDrops.TAKEN : DeathDrops.DROPPED;
        taker.store(capture.withDeath(new BackupSummary.Death(plain(event.deathMessage()), killer(event), drops)));
    }

    private static String killer(PlayerDeathEvent event) {
        Entity killer = event.getEntity().getKiller() != null
                ? event.getEntity().getKiller() : event.getDamageSource().getCausingEntity();
        if (killer == null || killer.equals(event.getEntity())) {
            return null;
        }
        return killer instanceof Player player ? PlayerNames.real(player) : plain(killer.name());
    }

    private static String plain(Component text) {
        String plain = text == null ? "" : PlainTextComponentSerializer.plainText().serialize(text).trim();
        return plain.isEmpty() ? null : plain;
    }

    // --- Join, quit -------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        taker.take(event.getPlayer(), BackupCause.JOIN, null);
        restores.onJoin(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        taker.take(event.getPlayer(), BackupCause.QUIT, null);
        taker.forget(playerId);
        restores.onQuit(playerId);
        leaving.remove(playerId);
        dying.remove(playerId);
    }

    // --- World change -----------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getTo().getWorld() != event.getFrom().getWorld()) {
            leaving.put(event.getPlayer().getUniqueId(), event.getFrom());
        }
    }

    /** The items still are those of the world the player left, so that is the place the backup names. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Location from = leaving.remove(event.getPlayer().getUniqueId());
        String left = event.getFrom().getName();
        boolean known = from != null && from.getWorld() == event.getFrom();
        taker.copy(event.getPlayer(), BackupCause.WORLD_CHANGE, null).ifPresent(capture ->
                taker.store(capture.withPlace(new BackupSummary.Place(capture.place().server(), left,
                        known ? from.getX() : null, known ? from.getY() : null, known ? from.getZ() : null))));
    }
}
