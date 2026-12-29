package dev.universaladmin.modules.worlds.gui;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The game rules people look for first, then the rest by name - a list of
 * almost sixty has keep_inventory on its second page otherwise. Compared
 * without case and underscores: Minecraft 1.21.11 renamed keepInventory to
 * keep_inventory, and some rules altogether, so both names are here.
 */
final class GameRuleOrder {

    private static final List<String> FIRST = List.of(
            "keepinventory", "pvp", "mobgriefing", "dodaylightcycle", "advancetime", "doweathercycle", "advanceweather",
            "domobspawning", "spawnmobs", "doinsomnia", "spawnphantoms", "dofiretick", "firespreadradiusaroundplayer",
            "playerssleepingpercentage", "naturalregeneration", "naturalhealthregeneration", "doimmediaterespawn",
            "immediaterespawn", "falldamage", "announceadvancements", "showadvancementmessages", "showdeathmessages");

    static final Comparator<String> COMPARATOR = Comparator.comparingInt(GameRuleOrder::rank)
            .thenComparing(String.CASE_INSENSITIVE_ORDER);

    private GameRuleOrder() {
    }

    private static int rank(String rule) {
        int index = FIRST.indexOf(rule.replace("_", "").toLowerCase(Locale.ROOT));
        return index < 0 ? FIRST.size() : index;
    }
}
