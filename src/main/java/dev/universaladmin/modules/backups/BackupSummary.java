package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.UUID;

/**
 * Everything about one backup except the items themselves - what lists show
 * without loading, let alone reading, a single item.
 *
 * @param death      only for {@link BackupCause#DEATH}, otherwise {@code null}
 * @param takenBy    the staff member behind it (by hand, clear, restore), or {@code null}
 * @param restores   how often it was restored; {@code restoredAt}/{@code restoredBy} describe the last time
 * @param handedOut  how often single items were given out of it - see {@link Handout}
 */
public record BackupSummary(
        long id, UUID playerId, String playerName, BackupCause cause, Instant createdAt,
        Place place, Vitals vitals, Counts counts, Death death, String takenBy,
        int restores, Instant restoredAt, String restoredBy, int handedOut) {

    /** Whether something of it was given back before, so doing it again gives it out twice. */
    public boolean usedBefore() {
        return restores > 0 || handedOut > 0;
    }

    /** For somebody who knows the player by another name than the recorded one. */
    public BackupSummary calling(String name) {
        return new BackupSummary(id, playerId, name, cause, createdAt, place, vitals, counts, death, takenBy,
                restores, restoredAt, restoredBy, handedOut);
    }

    /**
     * Where the player was. {@code server} is {@code null} outside a network,
     * the coordinates are {@code null} if only the world is known.
     */
    public record Place(String server, String world, Double x, Double y, Double z) {

        public boolean hasPosition() {
            return world != null && x != null && y != null && z != null;
        }
    }

    /** @param progress towards the next level, 0 to 1 */
    public record Vitals(int level, float progress, double health, int food, String gameMode) {

        public boolean creative() {
            return "CREATIVE".equals(gameMode);
        }
    }

    /**
     * @param items      every item of the inventory, armour and offhand, stacks counted by size
     * @param slots      how many slots those take up
     * @param enderSlots how many slots of the ender chest are in use
     */
    public record Counts(int items, int slots, int enderSlots) {

        public boolean empty() {
            return slots == 0 && enderSlots == 0;
        }
    }

    /** @param message plain text, {@code null} if there was none; {@code killer} a player or creature, or {@code null} */
    public record Death(String message, String killer, DeathDrops drops) {
    }
}
