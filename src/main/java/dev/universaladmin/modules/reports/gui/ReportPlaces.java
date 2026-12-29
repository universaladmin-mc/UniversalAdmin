package dev.universaladmin.modules.reports.gui;

import dev.universaladmin.gui.PlayerMenuEntry;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Where which button is on a report (ADR 0037). What is on the player's
 * profile as well is in the same place there: the row about their record, and
 * the whole punish row.
 */
final class ReportPlaces {

    static final int TARGET = 9;
    static final int REPORT_LABEL = 10;
    static final int REASON = 11;
    static final int REPORTER = 12;
    static final int MORE_REPORTS = 13;

    static final int STATUS = 18;
    static final int GO_LABEL = 19;
    static final int TO_PLACE = 20;
    static final int TO_PLAYER = 21;
    static final int INVENTORY = 22;
    static final int BRING = 25;

    static final int PUNISH_LABEL = 28;

    /** What extensions add; more than one of them are behind a "more" button. */
    static final int OTHERS = 36;
    static final int HANDLE_LABEL = 37;
    static final int TAKE = 38;
    static final int GIVE = 39;
    static final int COMMENT = 40;
    static final int RESOLVE = 42;
    static final int REJECT = 44;

    static final int PREVIOUS = 45;
    static final int POSITION = 49;
    static final int NEXT = 53;

    private static final Map<String, Integer> BUILT_IN = Map.ofEntries(
            Map.entry("core:moderation.history", 14),
            Map.entry("core:moderation.notes", 15),
            Map.entry("core:moderation.alts", 16),
            Map.entry("core:chat.violations", 17),
            Map.entry("core:moderation.watch", 23),
            Map.entry("core:backups.of", 24),
            // In place of bringing them on this server, for a player on another one.
            Map.entry("core:network.bring", BRING),
            Map.entry("core:network.send", 26),
            Map.entry("core:moderation.quick.template", 29),
            Map.entry("core:moderation.quick.warn", 30),
            Map.entry("core:moderation.quick.mute", 31),
            Map.entry("core:moderation.quick.kick", 32),
            Map.entry("core:moderation.quick.ban", 33),
            Map.entry("core:moderation.quick.freeze", 34),
            Map.entry("core:moderation.moderate", 35));

    /** What this page has a button of its own for. */
    private static final Set<String> NOT_HERE = Set.of("core:reports.about", "core:reports.back", "core:network.location");

    private ReportPlaces() {
    }

    static OptionalInt of(PlayerMenuEntry entry) {
        Integer slot = BUILT_IN.get(entry.id());
        return slot == null ? OptionalInt.empty() : OptionalInt.of(slot);
    }

    static boolean belongsHere(PlayerMenuEntry entry) {
        return !NOT_HERE.contains(entry.id());
    }

    static Map<String, Integer> all() {
        return BUILT_IN;
    }
}
