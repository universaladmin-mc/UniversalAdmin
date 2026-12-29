package dev.universaladmin.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StaffCommandsTest {

    @Test
    void whatWasTypedAndToWhomIsKept() {
        StaffCommands.Match give = StaffCommands.match("/give Ben diamond_block 64").orElseThrow();

        assertEquals("give Ben diamond_block 64", give.text());
        assertEquals("give", give.name());
        assertEquals("Ben", give.player());
    }

    /** The usual ways around a plain list of names. */
    @ParameterizedTest
    @ValueSource(strings = {"/op Ben", "/minecraft:op Ben", "/MINECRAFT:OP Ben", "  /op   Ben ", "/ op Ben",
            "/execute as @s run op Ben", "/minecraft:execute as @a at @s run minecraft:op Ben",
            "/execute as @s run execute at @s run op Ben", "/return run op Ben", "/execute if entity run run op Ben"})
    void namespacesAndCommandsInsideOthersAreSeen(String typed) {
        StaffCommands.Match match = StaffCommands.match(typed).orElseThrow();

        assertEquals("op", match.name());
        assertEquals("Ben", match.player());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/login secret", "/authme:login secret", "/register secret secret", "/changepassword old new", "/L secret",
            "/execute as @s run login secret", "/execute run login op Ben", "/execute run op Ben run login secret"})
    void whatMayContainAPasswordIsNeverRecorded(String typed) {
        assertEquals(Optional.empty(), StaffCommands.match(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/setblock ~ ~ ~ stone", "/fill 0 0 0 9 9 9 air", "/msg Ben run op Ben", "/tp Ben", "/operator Ben", "/", "",
            "/execute as Ben run say run", "/execute as Ben run", "/ban Ben", "/universaladmin:ban Ben", "/admin player Ben"})
    void everythingElseIsLeftOut(String typed) {
        assertEquals(Optional.empty(), StaffCommands.match(typed));
    }

    /** UniversalAdmin's own /ban is an action and in the log already; the game's is not. */
    @Test
    void theGamesOwnBanIsRecorded() {
        assertEquals("ban", StaffCommands.match("/minecraft:ban Ben cheating").orElseThrow().name());
    }

    @Test
    void theNameStandsWhereTheCommandHasIt() {
        assertEquals("Ben", StaffCommands.match("/gamemode creative Ben").orElseThrow().player());
        assertEquals("Ben", StaffCommands.match("/effect give Ben speed").orElseThrow().player());
        assertEquals("Ben", StaffCommands.match("/item replace entity Ben hotbar.0 with stone").orElseThrow().player());
        assertEquals("Ben", StaffCommands.match("/lp user Ben parent set admin").orElseThrow().player());
        assertNull(StaffCommands.match("/lp group admin permission set *").orElseThrow().player());
        assertNull(StaffCommands.match("/gamemode creative").orElseThrow().player());
        assertNull(StaffCommands.match("/give @a[distance=..5] diamond").orElseThrow().player());
        assertNull(StaffCommands.match("/stop").orElseThrow().player());
    }

    @Test
    void aLongCommandIsCutWhereItMattersLeast() {
        String item = "/give Ben stone[custom_name=\"" + "x".repeat(400) + "\"]";
        String text = StaffCommands.match(item).orElseThrow().text();
        assertEquals(200, text.length());
        assertTrue(text.startsWith("give Ben stone") && text.endsWith("..."), text);

        String hidden = "/execute as @a[tag=" + "y".repeat(300) + "] run op Ben";
        assertEquals("op Ben", StaffCommands.match(hidden).orElseThrow().text());
    }

    /** Everybody can type what they like: a long chain costs no more than its length. */
    @Test
    void aChainOfCommandsIsReadOnce() {
        String chain = "/" + "execute run ".repeat(5_000) + "op Ben";
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertTrue(StaffCommands.match(chain).isPresent()));
        assertFalse(StaffCommands.match("/" + "execute run ".repeat(5_000) + "say hi").isPresent());
    }
}
