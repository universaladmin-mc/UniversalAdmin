package dev.universaladmin.modules.worlds.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class GameRuleChangeTest {

    @Test
    void aWordIsNotSilentlyFalse() {
        // The server reads everything but "true" as false and reports success.
        assertNull(GameRuleChange.checked(Boolean.class, "yes"));
        assertNull(GameRuleChange.checked(Boolean.class, "1"));
        assertNull(GameRuleChange.checked(Boolean.class, null));
        assertEquals("true", GameRuleChange.checked(Boolean.class, " True "));
        assertEquals("false", GameRuleChange.checked(Boolean.class, "false"));
    }

    @Test
    void aTypoInANumberIsNotSilentlyZero() {
        // randomTickSpeed 0 stops every plant on the server.
        assertNull(GameRuleChange.checked(Integer.class, "3o"));
        assertNull(GameRuleChange.checked(Integer.class, "2.5"));
        assertNull(GameRuleChange.checked(Integer.class, "99999999999"));
        assertEquals("30", GameRuleChange.checked(Integer.class, " 30 "));
        assertEquals("-1", GameRuleChange.checked(Integer.class, "-1"));
    }

    @Test
    void theSpellingBeforeMinecraft12111IsRecognised() {
        assertEquals("keep_inventory", GameRuleChange.underscored("keepInventory"));
        assertEquals("random_tick_speed", GameRuleChange.underscored("randomTickSpeed"));
        assertEquals("keep_inventory", GameRuleChange.underscored("keep_inventory"));
    }
}
