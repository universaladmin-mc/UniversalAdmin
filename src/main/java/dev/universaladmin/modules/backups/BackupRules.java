package dev.universaladmin.modules.backups;

/**
 * Which moments are worth a backup. Pure, so every case is a test.
 *
 * <ul>
 *   <li>A cause set to 0 in {@code backups.keep} takes none.</li>
 *   <li>A death is always kept - where and how it happened matters even if
 *       the items are in an older backup. Only dying again with nothing,
 *       right after dying with nothing, adds nothing: a player killed over
 *       and over at the spawn must not push the one death that counts out of
 *       the list.</li>
 *   <li>Otherwise nothing is stored for a player who carries nothing, nor
 *       for one who still carries exactly what the newest backup holds.</li>
 * </ul>
 */
public final class BackupRules {

    public enum Decision {
        STORE,
        OFF,
        EMPTY,
        UNCHANGED
    }

    private BackupRules() {
    }

    /** @param newest the player's newest backup, whatever its cause, or {@code null} */
    static Decision decide(BackupCause cause, int keep, InventoryPacker.Packed packed, int level, BackupRepository.Newest newest) {
        if (keep <= 0) {
            return Decision.OFF;
        }
        boolean nothing = packed.counts().empty() && level == 0;
        boolean unchanged = newest != null && newest.fingerprint().equals(packed.fingerprint());
        if (cause == BackupCause.DEATH) {
            boolean again = unchanged && packed.counts().slots() == 0 && newest.summary().cause() == BackupCause.DEATH;
            return again ? Decision.UNCHANGED : Decision.STORE;
        }
        if (nothing) {
            return Decision.EMPTY;
        }
        return unchanged ? Decision.UNCHANGED : Decision.STORE;
    }
}
