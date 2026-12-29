package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.junit.jupiter.api.Test;

class LegacyCodesTest {

    private static String shown(String text) {
        return LegacyComponentSerializer.legacySection().serialize(ComponentMessages.render(LegacyCodes.toMiniMessage(text)));
    }

    @Test
    void miniMessageAloneThrowsOnAnOldColourCode() {
        // Why this class exists.
        assertThrows(RuntimeException.class, () -> ComponentMessages.render("§cMaintenance"));
    }

    @Test
    void oldCodesLookTheWayTheyAlwaysDid() {
        assertEquals("§cMaintenance", shown("§cMaintenance"));
        assertEquals("§c§lBack §esoon", shown("§c§lBack §esoon"));
        assertEquals("§cBack soon", shown("§cBack §§soon").replace("§§", ""));
    }

    @Test
    void tagsAndHexColoursKeepWorkingNextToThem() {
        assertEquals("<reset><#ff8800>Hi <bold>there", LegacyCodes.toMiniMessage("§x§f§f§8§8§0§0Hi <bold>there"));
        assertEquals("<red>unchanged", LegacyCodes.toMiniMessage("<red>unchanged"));
        assertEquals(null, LegacyCodes.toMiniMessage(null));
    }
}
