package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.ComponentMessages;
import java.nio.file.Path;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** A title stands on the light grey of a chest and in the dark tooltip of the header; only the first one is changed. */
class WindowTitleTest {

    @Test
    void everyColourOfTheGameBecomesReadable() {
        for (NamedTextColor color : NamedTextColor.NAMES.values()) {
            TextColor shown = WindowTitle.readable(Component.text("Players", color)).color();
            assertTrue(WindowTitle.contrast(shown) >= WindowTitle.CONTRAST, color + " became " + shown);
        }
        assertTrue(WindowTitle.contrast(NamedTextColor.GOLD) < 1.5);
    }

    @Test
    void aColourStaysTheColourItWas() {
        TextColor gold = WindowTitle.readable(Component.text("Players", NamedTextColor.GOLD)).color();
        assertTrue(gold.red() > gold.green() && gold.green() > gold.blue(), gold.toString());

        TextColor red = WindowTitle.readable(Component.text("Delete?", NamedTextColor.RED)).color();
        assertTrue(red.red() > 2 * red.green() && red.green() == red.blue(), red.toString());

        assertEquals(Component.text("Players", NamedTextColor.BLACK), WindowTitle.readable(Component.text("Players", NamedTextColor.BLACK)));
        // Without a colour the game writes titles in its own dark grey.
        assertEquals(Component.text("Players"), WindowTitle.readable(Component.text("Players")));
    }

    @Test
    void theTitlesOfTheLanguageFilesAreReadableInAllTheirParts() {
        for (String language : List.of("en_US", "de_DE")) {
            YamlConfiguration texts = YamlConfiguration.loadConfiguration(Path.of("src/main/resources/lang", language + ".yml").toFile());
            for (String key : texts.getKeys(true)) {
                if (key.endsWith("title") && texts.isString(key)) {
                    check(key, WindowTitle.readable(ComponentMessages.render(texts.getString(key))));
                }
            }
        }
    }

    private static void check(String key, Component part) {
        assertTrue(part.color() == null || WindowTitle.contrast(part.color()) >= WindowTitle.CONTRAST, key + ": " + part.color());
        part.children().forEach(child -> check(key, child));
    }
}
