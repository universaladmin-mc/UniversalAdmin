package dev.universaladmin.modules.players.gui;

import dev.universaladmin.gui.PlayerMenuEntry;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Where which button is on a profile (ADR 0037): always in the same place,
 * whether or not its neighbours are there, so that a hand finds it without
 * the eye. The buttons of the built-in modules are known here by their id;
 * what an extension adds comes after them, see {@link #shown}.
 */
final class ProfilePlaces {

    /** Info column, then one label per row. */
    static final int STATE = 9;
    static final int RECORD_LABEL = 10;
    static final int WHERE = 18;
    static final int GO_LABEL = 19;
    static final int TIMES = 27;
    static final int PUNISH_LABEL = 28;
    static final int BODY = 36;
    static final int HELP_LABEL = 37;

    static final int TELEPORT = 21;
    static final int INVENTORY = 22;
    static final int ENDER_CHEST = 23;
    static final int EFFECTS = 24;
    static final int BRING = 25;
    static final int HEAL = 38;
    static final int FEED = 39;
    static final int FLY = 40;
    static final int ACTIONS = 41;
    /** For extensions; what does not fit is behind the last one. */
    static final int FIRST_OTHER = 43;
    static final int LAST_OTHER = 44;

    static final int PREVIOUS = 45;
    static final int UUID = 49;
    static final int IP_ADDRESS = 50;
    static final int NEXT = 53;

    private static final Map<String, Integer> BUILT_IN = Map.ofEntries(
            Map.entry("core:moderation.history", 11),
            Map.entry("core:moderation.notes", 12),
            Map.entry("core:moderation.alts", 13),
            Map.entry("core:reports.about", 14),
            Map.entry("core:chat.violations", 15),
            Map.entry("core:audit.about", 16),
            Map.entry("core:nick.profile", 17),
            Map.entry("core:moderation.watch", 20),
            // In place of the teleport and the bringing on this server, for a player on another one.
            Map.entry("core:network.location", TELEPORT),
            Map.entry("core:network.bring", BRING),
            Map.entry("core:network.send", 26),
            Map.entry("core:moderation.quick.template", 29),
            Map.entry("core:moderation.quick.warn", 30),
            Map.entry("core:moderation.quick.mute", 31),
            Map.entry("core:moderation.quick.kick", 32),
            Map.entry("core:moderation.quick.ban", 33),
            Map.entry("core:moderation.quick.freeze", 34),
            Map.entry("core:moderation.moderate", 35),
            Map.entry("core:backups.of", 42),
            Map.entry("core:reports.back", 47));

    private ProfilePlaces() {
    }

    static OptionalInt of(PlayerMenuEntry entry) {
        Integer slot = BUILT_IN.get(entry.id());
        return slot == null ? OptionalInt.empty() : OptionalInt.of(slot);
    }

    /** Every slot a built-in button may use - for a test that no two share one. */
    static Map<String, Integer> all() {
        return BUILT_IN;
    }

    /** How many of {@code others} are on the page itself; the rest is behind a "more" button. */
    static int shown(List<?> others) {
        int room = LAST_OTHER - FIRST_OTHER + 1;
        return others.size() <= room ? others.size() : room - 1;
    }
}
