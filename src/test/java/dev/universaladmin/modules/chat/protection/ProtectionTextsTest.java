package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.chat.protection.detect.InvalidEntryException;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** Texts whose keys are put together at runtime, and config.yml, fit the rules and settings there are. */
class ProtectionTextsTest {

    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void everyRuleSettingAndProblemHasItsTexts(String language) {
        List<String> keys = new ArrayList<>();
        for (ProtectionRule rule : ProtectionRule.values()) {
            for (String text : List.of("name", "explained", "limit", "found", "blocked")) {
                keys.add("chat.protection.rule." + rule.id() + "." + text);
            }
            if (rule.canReplace()) {
                keys.add("chat.protection.rule." + rule.id() + ".replace");
            }
        }
        for (Reaction reaction : Reaction.values()) {
            keys.add("chat.protection.reaction." + reaction.id() + ".done");
            if (reaction != Reaction.REPLACE) {
                keys.add("chat.protection.reaction." + reaction.id() + ".does");
            }
        }
        for (Surface surface : Surface.values()) {
            keys.add("chat.protection.surface." + surface.id());
            if (surface != Surface.CHAT) {
                keys.add("chat.protection.gui.surface-hint." + surface.id());
            }
        }
        for (InvalidEntryException.Problem problem : InvalidEntryException.Problem.values()) {
            keys.add("chat.protection.words.problem." + problem.id());
        }
        for (WordEntry.Kind kind : WordEntry.Kind.values()) {
            keys.add("chat.protection.gui.words-kind." + kind.name().toLowerCase(Locale.ROOT));
        }
        for (SettingDefinition<?> setting : ProtectionSettings.all()) {
            keys.add("settings.entry." + setting.key().configPath() + ".name");
            keys.add("settings.entry." + setting.key().configPath() + ".description");
        }
        for (String action : List.of("chat-protection-change", "chat-protection-word-add", "chat-protection-word-remove")) {
            keys.add("audit.entry.core." + action + ".title");
            keys.add("audit.entry.core." + action + ".text");
        }
        YamlConfiguration texts = YamlConfiguration.loadConfiguration(new File("src/main/resources/lang/" + language + ".yml"));

        assertEquals(List.of(), keys.stream().filter(key -> !texts.isString(key)).toList());
    }

    @Test
    void configYmlHasEverySettingWithItsDefault() {
        ProtectionFixture fresh = new ProtectionFixture();
        ProtectionFixture bundled = new ProtectionFixture();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));

        for (SettingDefinition<?> setting : ProtectionSettings.all()) {
            SettingKey<?> key = setting.key();
            assertTrue(config.isSet(key.configPath()), key.configPath());
            bundled.config.set(key.configPath(), config.get(key.configPath()));
        }
        assertEquals(List.of(), bundled.settings.reload().validationErrors());
        for (SettingDefinition<?> setting : ProtectionSettings.all()) {
            assertEquals(fresh.settings.get(setting.key()), bundled.settings.<Object>get(cast(setting.key())), setting.key().configPath());
        }
        assertEquals(ProtectionSettings.all().size(), config.getConfigurationSection("chat.protection").getValues(true).values().stream()
                .filter(value -> !(value instanceof org.bukkit.configuration.ConfigurationSection)).count());
    }

    @SuppressWarnings("unchecked")
    private static SettingKey<Object> cast(SettingKey<?> key) {
        return (SettingKey<Object>) key;
    }
}
