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

/** A title stands on the light grey of a chest, above a form on the landscape, and in the dark tooltip of the header, where it is not changed. */
class WindowTitleTest {

    @Test
    void everyColourOfTheGameBecomesReadable() {
        for (NamedTextColor color : NamedTextColor.NAMES.values()) {
            TextColor shown = WindowTitle.readable(Component.text("Players", color)).color();
            assertTrue(WindowTitle.contrast(shown, WindowTitle.BACKGROUND) >= WindowTitle.CONTRAST, color + " became " + shown);
        }
        assertTrue(WindowTitle.contrast(NamedTextColor.GOLD, WindowTitle.BACKGROUND) < 1.5);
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
    void everyColourOfTheGameBecomesReadableAboveAForm() {
        for (NamedTextColor color : NamedTextColor.NAMES.values()) {
            TextColor shown = WindowTitle.onLandscape(Component.text("Regions", color)).color();
            assertTrue(WindowTitle.contrast(shown, WindowTitle.SKY) >= WindowTitle.CONTRAST_ON_SKY, color + " became " + shown);
            // On a dark forest as well.
            assertTrue(WindowTitle.contrast(shown, NamedTextColor.BLACK) > 10, color + " became " + shown);
        }
        assertTrue(WindowTitle.contrast(NamedTextColor.WHITE, WindowTitle.SKY) > WindowTitle.CONTRAST_ON_SKY);
        assertTrue(WindowTitle.contrast(NamedTextColor.DARK_GREEN, WindowTitle.SKY) < 1.5);
    }

    @Test
    void aTitleAboveAFormStaysTheColourItWasInAllItsParts() {
        Component title = Component.text("Delete ", NamedTextColor.DARK_GREEN).append(Component.text("market", NamedTextColor.RED));
        Component shown = WindowTitle.onLandscape(title);

        assertTrue(shown.color().green() > shown.color().red() && shown.color().red() == shown.color().blue(), shown.color().toString());
        TextColor red = shown.children().getFirst().color();
        assertTrue(red.red() > red.green() && red.green() == red.blue(), red.toString());
        // Without a colour the game writes it in white.
        assertEquals(Component.text("Regions"), WindowTitle.onLandscape(Component.text("Regions")));
        assertEquals(Component.text("Regions", NamedTextColor.WHITE), WindowTitle.onLandscape(Component.text("Regions", NamedTextColor.WHITE)));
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
        assertTrue(part.color() == null || WindowTitle.contrast(part.color(), WindowTitle.BACKGROUND) >= WindowTitle.CONTRAST, key + ": " + part.color());
        part.children().forEach(child -> check(key, child));
    }
}
