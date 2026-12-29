package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.ComponentMessages;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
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

    private static List<String> plain(List<Component> lines) {
        return lines.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }
}
