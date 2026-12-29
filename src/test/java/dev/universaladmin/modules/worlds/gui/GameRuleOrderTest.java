package dev.universaladmin.modules.worlds.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What people look for is on the first page - under the old names of the rules and the new ones. */
class GameRuleOrderTest {

    @Test
    void theOnesPeopleLookForComeFirstThenByName() {
        assertEquals(List.of("keepInventory", "mobGriefing", "doDaylightCycle", "announceAdvancements", "zombies"),
                sorted("zombies", "announceAdvancements", "doDaylightCycle", "mobGriefing", "keepInventory"));
    }

    @Test
    void theNamesOfNewerVersionsAreKnown() {
        assertEquals(List.of("keep_inventory", "pvp", "mob_griefing", "advance_time", "spawn_mobs", "block_explosion_drop_decay"),
                sorted("advance_time", "block_explosion_drop_decay", "spawn_mobs", "mob_griefing", "pvp", "keep_inventory"));
    }

    private static List<String> sorted(String... rules) {
        List<String> list = new ArrayList<>(List.of(rules));
        list.sort(GameRuleOrder.COMPARATOR);
        return list;
    }
}
