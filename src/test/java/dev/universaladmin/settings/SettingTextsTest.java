package dev.universaladmin.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SettingTextsTest {

    private final MessageService german = RealMessages.load("de_DE");

    @Test
    void valuesAreWords() {
        assertEquals("an", SettingTexts.value(german, "gui.confirmations", "true"));
        assertEquals("Deutsch", SettingTexts.value(german, "general.language", "de_DE"));
        assertEquals("Français", SettingTexts.value(german, "general.language", "fr_FR"));
        assertEquals("ablehnen", SettingTexts.value(german, "database.when-login-check-fails", "refuse"));
        assertEquals("leer", SettingTexts.value(german, "nick.random-names", ""));
        assertEquals("ban, mute", SettingTexts.value(german, "commands.shortcuts.disabled", "ban, mute"));
        assertEquals("discord.channel", SettingTexts.name(german, "discord.channel"));
    }

    @Test
    void whatDoesNotFitIsSaidInTheReadersLanguage() {
        SettingDefinition<Integer> days = SettingDefinition.builder(SettingKey.of("test", "test.days"), SettingTypes.INTEGER, 5)
                .validator(SettingValidators.intRange(0, 30)).build();
        SettingDefinition<Duration> interval = SettingDefinition.builder(SettingKey.of("test", "test.interval"), SettingTypes.DURATION, Duration.ofMinutes(30))
                .validator(SettingValidators.durationRange(Duration.ofMinutes(5), Duration.ofHours(24))).build();

        assertEquals(Optional.of("\"viele\" passt hier nicht. Erwartet wird eine ganze Zahl, z. B. 30."), SettingTexts.problem(german, days, "viele"));
        assertEquals(Optional.of("Es muss zwischen 0 und 30 liegen."), SettingTexts.problem(german, days, "99"));
        assertEquals(Optional.of("Es muss zwischen 5m und 1d liegen."), SettingTexts.problem(german, interval, "1s"));
        assertEquals(Optional.empty(), SettingTexts.problem(german, days, " 7 "));
    }

    @Test
    void aChoiceWithoutANameShowsItsValue() {
        assertEquals("block", SettingTexts.value(german, "chat.protection.unknown", "block"));
        assertEquals(List.of("de_DE", "en_US"), german.availableLocales().stream().sorted().toList());
    }
}
