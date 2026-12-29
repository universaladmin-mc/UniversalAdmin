package dev.universaladmin.modules.worlds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.GameNames;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** A time typed the way people write it lands where the clock in the game shows the same. */
class WorldTimeTest {

    @Test
    void aClockTimeBecomesTheTicksThatShowIt() {
        for (String typed : new String[] {"06:00", "12:00", "14:30", "00:00", "05:59", "23:45"}) {
            assertEquals(typed, GameNames.clock(WorldTime.parse(typed).orElseThrow()));
        }
        assertEquals(OptionalLong.of(18000), WorldTime.parse("24:00"));
        assertEquals(OptionalLong.of(1000), WorldTime.parse(" 7.00 "));
    }

    @Test
    void aPlainNumberIsTicksLikeInTheGamesOwnCommand() {
        assertEquals(OptionalLong.of(13000), WorldTime.parse("13000"));
        assertEquals(OptionalLong.of(0), WorldTime.parse("0"));
    }

    @Test
    void anythingElseIsNoTime() {
        for (String typed : new String[] {"", "noon", "25:00", "24:30x", "12:60", "-5", "99999", "1:2:3", null}) {
            assertTrue(WorldTime.parse(typed).isEmpty(), typed);
        }
    }

    @Test
    void theChoicesShowTheTimeTheirTextNames() {
        assertEquals("06:00", GameNames.clock(WorldTime.MORNING.ticks()));
        assertEquals("12:00", GameNames.clock(WorldTime.NOON.ticks()));
        assertEquals("18:00", GameNames.clock(WorldTime.EVENING.ticks()));
        assertEquals("20:00", GameNames.clock(WorldTime.NIGHT.ticks()));
    }
}
