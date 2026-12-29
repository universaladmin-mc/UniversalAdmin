package dev.universaladmin.modules.backups;

import java.util.Locale;
import java.util.Optional;

/** Why a backup was taken. Stored by name, so constants are never renamed. */
public enum BackupCause {
    DEATH("death", 30),
    QUIT("quit", 10),
    JOIN("join", 10),
    WORLD_CHANGE("world-change", 10),
    /** Taken every {@code backups.interval}. */
    INTERVAL("interval", 10),
    /** Before staff emptied the inventory through UniversalAdmin. */
    CLEAR("before-clear", 10),
    /** Before the player entered staff mode. */
    STAFF_MODE("before-staff-mode", 5),
    /** Before another backup was restored - restoring this one undoes that. */
    RESTORE("before-restore", 10),
    /** Taken by hand: {@code /admin backup <player>}. */
    MANUAL("manual", 20);

    private final String key;
    private final int keepByDefault;

    BackupCause(String key, int keepByDefault) {
        this.key = key;
        this.keepByDefault = keepByDefault;
    }

    /** The name in config.yml ({@code backups.keep.<key>}) and in the language files. */
    public String key() {
        return key;
    }

    int keepByDefault() {
        return keepByDefault;
    }

    /** The cause stored as {@code name}; empty for one a newer version wrote. */
    public static Optional<BackupCause> of(String name) {
        try {
            return Optional.of(valueOf(name.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
