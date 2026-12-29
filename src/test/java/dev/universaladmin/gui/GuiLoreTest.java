package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.ComponentMessages;
import java.nio.file.Path;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class GuiLoreTest {

    @Test
    void breaksBetweenWords() {
        assertEquals(List.of("Nobody can join", "until you switch it", "off again."),
                plain(GuiLore.wrap(Component.text("Nobody can join until you switch it off again."), 19)));
    }

    @Test
    void aShortTextStaysOneLineAndAnEmptyOneIsNone() {
        assertEquals(List.of("Click to open"), plain(GuiLore.wrap(Component.text("Click to open"))));
        assertEquals(List.of(), GuiLore.wrap(Component.empty()));
        assertEquals(List.of(), GuiLore.wrap(Component.text("   ")));
    }

    @Test
    void aWordLongerThanALineGetsItsOwn() {
        assertEquals(List.of("see", "https://example.org/a/long/address", "for more"),
                plain(GuiLore.wrap(Component.text("see https://example.org/a/long/address for more"), 12)));
    }

    /** A console command can be one word of several hundred characters. */
    @Test
    void aWordThatWouldRunOffTheScreenIsBroken() {
        assertEquals(List.of("give Steve", "x".repeat(42), "x".repeat(42), "x".repeat(16) + " 1"),
                plain(GuiLore.wrap(Component.text("give Steve " + "x".repeat(100) + " 1"))));
        assertEquals(List.of("x".repeat(42), "x".repeat(18) + "!"), plain(GuiLore.wrap(
                Component.textOfChildren(Component.text("x".repeat(60), NamedTextColor.WHITE), Component.text("!")))));
    }

    @Test
    void aLineBreakInTheTextStaysOne() {
        assertEquals(List.of("one", "", "two"), plain(GuiLore.wrap(Component.text("one\n\ntwo"))));
    }

    /** A style may change inside a word ("<white>Notch</white>.") - that is no place to break. */
    @Test
    void stylesGoOnInTheNextLineAndDoNotSplitWords() {
        List<Component> lines = GuiLore.wrap(ComponentMessages.render("<gray>Take the case over from <white>Jonas_Mod</white>, he reads that."), 26);

        assertEquals(List.of("Take the case over from", "Jonas_Mod, he reads that."), plain(lines));
        assertEquals(Component.textOfChildren(Component.text("Jonas_Mod", NamedTextColor.WHITE),
                Component.text(", he reads that.", NamedTextColor.GRAY)), lines.get(1));
    }

    @Test
    void aNameOnlyTheClientKnowsStaysWhole() {
        List<Component> lines = GuiLore.wrap(Component.text("Most of them: ").append(Component.translatable("entity.minecraft.cow")), 15);

        assertEquals(2, lines.size());
        assertTrue(lines.get(1).toString().contains("entity.minecraft.cow"));
    }

    /** The game never wraps a tooltip, so no text may get to one in a line that is too long - whichever page shows it. */
    @Test
    void noTextOfTheLanguageFilesMakesAWideTooltip() {
        for (String language : List.of("en_US", "de_DE")) {
            YamlConfiguration texts = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/lang", language + ".yml").toFile());
            for (String key : texts.getKeys(true)) {
                if (texts.isString(key)) {
                    for (Component line : GuiLore.fit(List.of(ComponentMessages.render(texts.getString(key))))) {
                        String plain = PlainTextComponentSerializer.plainText().serialize(line);
                        assertTrue(plain.length() <= GuiLore.WIDEST || !plain.contains(" "), language + " " + key + ": " + plain);
                    }
                }
            }
        }
    }

    /** What is put into a text only while the server runs is no exception: a list of all modules, of all protected types. */
    @Test
    void aLineThatOnlyGetsLongWithItsValuesIsWrappedToo() {
        Component modules = ComponentMessages.render("<gray>players, moderation, server, worlds, whitelist, performance, audit-log, settings, reports, chat");
        Component kinds = Component.text("Value: ").append(Component.translatable("entity.minecraft.cow")).append(Component.text(", ".repeat(3)))
                .append(Component.text("VILLAGER, WANDERING_TRADER, ARMOR_STAND, ITEM_FRAME"));

        for (Component line : GuiLore.fit(List.of(modules, kinds))) {
            assertTrue(GuiLore.length(line) <= GuiLore.WIDTH, line.toString());
        }
        List<Component> narrow = List.of(Component.text("Click to open"), Component.empty());
        assertEquals(narrow, GuiLore.fit(narrow));
    }

    private static List<String> plain(List<Component> lines) {
        return lines.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }
}
