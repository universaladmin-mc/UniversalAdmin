package dev.universaladmin.modules.backups;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** What of a backup is given back. */
public enum RestoreScope {
    /** Inventory, armour, offhand, ender chest, experience, health and food. */
    EVERYTHING("all"),
    /** Inventory, armour and offhand. */
    INVENTORY("inventory"),
    ENDER_CHEST("enderchest"),
    EXPERIENCE("xp");

    private final String word;

    RestoreScope(String word) {
        this.word = word;
    }

    /** How it is written in {@code /admin restore}. */
    public String word() {
        return word;
    }

    public boolean inventory() {
        return this == EVERYTHING || this == INVENTORY;
    }

    public boolean enderChest() {
        return this == EVERYTHING || this == ENDER_CHEST;
    }

    public boolean experience() {
        return this == EVERYTHING || this == EXPERIENCE;
    }

    /** Its text key below {@code backups.scope}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static Optional<RestoreScope> ofWord(String word) {
        return Arrays.stream(values()).filter(scope -> scope.word.equalsIgnoreCase(word)).findFirst();
    }
}
