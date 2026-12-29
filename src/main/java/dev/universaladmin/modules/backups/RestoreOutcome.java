package dev.universaladmin.modules.backups;

/** What became of a restore. */
public sealed interface RestoreOutcome {

    /**
     * @param before     the backup of what the player carried until now - restoring it undoes this; {@code null} if
     *                   there is nothing to undo or those backups are switched off
     * @param unreadable how many items are missing because this server cannot read them
     */
    record Applied(BackupSummary backup, RestoreScope scope, BackupSummary before, int unreadable) implements RestoreOutcome {
    }

    /** Stored; happens as soon as the player can get it. */
    record Waiting(RestoreOrder order, Until until) implements RestoreOutcome {
    }

    /** No such backup of this player. */
    record NotFound() implements RestoreOutcome {
    }

    /** The items cannot be read on this server. */
    record Unreadable() implements RestoreOutcome {
    }

    /** Another restore is waiting for the player already. */
    record AlreadyWaiting(RestoreOrder order) implements RestoreOutcome {
    }

    /** Somebody else restored it, or gave out items of it, since the staff member last looked. {@code backup} is what it is now. */
    record RestoredMeanwhile(BackupSummary backup) implements RestoreOutcome {
    }

    /** Another restore for the player is running in this moment. */
    record Busy() implements RestoreOutcome {
    }

    /** The player's inventory did not keep still long enough; nothing was changed. */
    record Unsteady() implements RestoreOutcome {
    }

    /** A waiting restore that did not work out again and again: it stays stored until the player joins again. */
    record GivenUp(RestoreOrder order, Obstacle obstacle) implements RestoreOutcome {
    }

    /** Why a waiting restore was given up for now. */
    enum Obstacle {
        /** Something in the inventory never keeps still. */
        UNSTEADY,
        /** The backup is gone or cannot be read on this server. */
        UNREADABLE,
        /** An error, e.g. of the database - it is in the log. */
        ERROR
    }

    /** What a waiting restore waits for. */
    enum Until {
        JOIN,
        OTHER_SERVER,
        RESPAWN,
        STAFF_MODE_LEFT
    }
}
