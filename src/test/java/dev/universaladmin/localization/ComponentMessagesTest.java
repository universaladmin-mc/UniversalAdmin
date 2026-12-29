package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    /** The game refuses the whole message for an address like these, so a typo in lang/ could keep a kick from showing its reason. */
    @ParameterizedTest
    @ValueSource(strings = {"https://example.com/ban appeal", "https://example.com/?ban={0}", "example.com", "mailto:admin@example.com", ""})
    void aLinkTheGameDoesNotAcceptIsJustText(String address) {
        Component text = ComponentMessages.render("<gray>Appeal: <hover:show_text:'x'><click:open_url:'" + address + "'>here</click></hover>");

        assertEquals(ComponentMessages.render("<gray>Appeal: <hover:show_text:'x'>here</hover>"), text.compact());
    }

    @Test
    void aScreenHasNothingToClickAndKeepsTheRest() {
        assertEquals(ComponentMessages.render("<gray>Appeal: on <b>our</b> page"), ComponentMessages.renderScreen(
                "<gray>Appeal: <HOVER:show_text:'x'><click:open_url:'https://example.com/ban appeal'>on <b>our</b></click></hover> page").compact());
        assertEquals(ComponentMessages.render("on our page"), ComponentMessages.renderScreen(
                "<selector:'@e[broken'><nbt:block:nowhere:path><score:@s:none><click:open_url>on our page").compact());
        assertEquals("§cAppeal", LegacyComponentSerializer.legacySection().serialize(ComponentMessages.renderScreen("§cAppeal")));
    }

    @Test
    void aHeadNobodyCanHaveDoesNotCostTheScreen() {
        for (String name : List.of("ANameThatIsTooLong", "'Not a name'", "J\u00f6rg", "''")) {
            assertEquals(ComponentMessages.render("Closed"), ComponentMessages.renderScreen("<head:" + name + ">Closed"), name);
        }
        for (String head : List.of("Notch", "069a79f4-44e9-4726-a5be-fca90e38aaf5", "entity/player/wide/steve", "Notch:false")) {
            String text = "<red><head:" + head + ">Closed";
            assertEquals(ComponentMessages.render(text), ComponentMessages.renderScreen(text), head);
        }
    }

    @Test
    void otherLinksAndClicksStay() {
        for (String click : List.of("open_url:'https://example.com/appeal?ban=1#top'", "open_url:HTTP://example.com", "run_command:'/a b {0}'")) {
            String text = "<gray>Appeal: <click:" + click + ">here</click>";
            assertEquals(MiniMessage.miniMessage().deserialize(text), ComponentMessages.render(text));
        }
    }
}
