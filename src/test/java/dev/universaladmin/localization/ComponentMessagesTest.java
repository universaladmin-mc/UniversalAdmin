package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** Old colour codes in a text a server owner wrote - MiniMessage alone throws on them. */
class ComponentMessagesTest {

    private static String shown(String text) {
        return LegacyComponentSerializer.legacySection().serialize(ComponentMessages.render(text));
    }

    @Test
    void oldCodesLookTheWayTheyAlwaysDid() {
        assertEquals("§cMaintenance", shown("§cMaintenance"));
        assertEquals("§c§lBack §esoon", shown("§c§lBack §esoon"));
    }

    @Test
    void aStraySectionSignIsLeftOut() {
        assertEquals("Back soon", PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render("§cBack §§soon§")));
    }

    @Test
    void tagsAndHexColoursKeepWorkingNextToThem() {
        assertEquals(ComponentMessages.render("<reset><#ff8800>Hi <bold>there"), ComponentMessages.render("§x§f§f§8§8§0§0Hi <bold>there"));
        assertEquals("§cunchanged", shown("<red>unchanged"));
    }
}
