package dev.universaladmin.modules.backups;

import dev.universaladmin.backup.InventoryBackups;
import dev.universaladmin.core.PlayerNames;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Takes the automatic backups: for events ({@link BackupListener}), every
 * {@code backups.interval}, and before another part of UniversalAdmin
 * changes an inventory. Copies the items at once and leaves the rest to
 * {@link BackupService}. Main thread only.
 */
public final class BackupTaker implements InventoryBackups {

    /** Players backed up by the interval per second - a full server is spread over a few seconds. */
    private static final int PER_SECOND = 10;

    private final BackupService backups;
    private final BukkitPlayerInventories players;
    private final Supplier<Duration> interval;
    private final Logger logger;
    /** When the interval last looked at a player ({@link System#nanoTime()}). */
    private final Map<UUID, Long> lastLook = new ConcurrentHashMap<>();

    public BackupTaker(BackupService backups, BukkitPlayerInventories players, Supplier<Duration> interval, Logger logger) {
        this.backups = backups;
        this.players = players;
        this.interval = interval;
        this.logger = logger;
    }

    /**
     * Backs {@code player} up if {@code cause} is switched on - unless they
     * are on the death screen, where the backup of their death holds it all.
     * Never throws: what comes after it - staff mode, the next player when
     * the server stops - must happen anyway.
     */
    void take(Player player, BackupCause cause, String takenBy) {
        if (player.isDead()) {
            return;
        }
        try {
            copy(player, cause, takenBy).ifPresent(this::store);
        } catch (RuntimeException | LinkageError e) {
            logger.log(Level.WARNING, "Could not back up the inventory of " + PlayerNames.real(player) + " (" + cause.key() + ")", e);
        }
    }

    /** The first half of {@link #take}, for an event that is not decided yet. */
    Optional<InventoryCapture> copy(Player player, BackupCause cause, String takenBy) {
        return backups.wanted(cause) ? players.capture(player, cause, takenBy) : Optional.empty();
    }

    /** The second half: the rest happens in the background, and a failure is logged there. */
    void store(InventoryCapture capture) {
        backups.save(capture);
    }

    @Override
    public void beforeChange(Player player, Reason reason, String by) {
        take(player, switch (reason) {
            case CLEAR -> BackupCause.CLEAR;
            case STAFF_MODE -> BackupCause.STAFF_MODE;
        }, by);
    }

    /** Once a second: backs up the players whose last look is an interval ago. */
    void tick() {
        Duration every = interval.get();
        if (every.isZero() || !backups.wanted(BackupCause.INTERVAL)) {
            lastLook.clear();
            return;
        }
        long nanos = Math.max(every.toNanos(), BackupsSettings.SHORTEST_INTERVAL.toNanos());
        long now = System.nanoTime();
        int looked = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            Long last = lastLook.putIfAbsent(player.getUniqueId(), now);
            if (last != null && now - last >= nanos && looked < PER_SECOND) {
                looked++;
                lastLook.put(player.getUniqueId(), now);
                take(player, BackupCause.INTERVAL, null);
            }
        }
    }

    void forget(UUID playerId) {
        lastLook.remove(playerId);
    }
}
