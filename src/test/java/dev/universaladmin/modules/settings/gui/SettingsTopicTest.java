package dev.universaladmin.modules.settings.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingTypes;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Every option of config.yml is found under a topic somebody would look in, by a name they can read. */
class SettingsTopicTest {

    /** Not in the menu, see {@code SettingsGuiContext}. */
    private static final List<String> NOT_OFFERED = List.of("config-version", "web.enabled", "maintenance.enabled");

    @Test
    void everyOptionBelongsToATopic() throws Exception {
        assertEquals(List.of(), options().stream().filter(path -> SettingsTopic.of(path).isEmpty()).toList(), "without a topic");
    }

    @Test
    void everyOptionAndEveryTopicHasANameInBothLanguages() throws Exception {
        for (String language : new String[] {"en_US", "de_DE"}) {
            MessageService messages = RealMessages.load(language);
            List<String> keys = new ArrayList<>();
            options().forEach(path -> keys.addAll(List.of("settings.entry." + path + ".name", "settings.entry." + path + ".description")));
            Arrays.stream(SettingsTopic.values()).forEach(topic -> keys.addAll(
                    List.of("settings.topic." + topic.id() + ".name", "settings.topic." + topic.id() + ".description")));
            Arrays.stream(SettingsTopic.Group.values()).forEach(group -> keys.add("settings.gui.home.group." + group.name().toLowerCase(java.util.Locale.ROOT)));
            assertEquals(List.of(), keys.stream().filter(key -> !messages.has(MessageKey.of(key))).toList(), language);
        }
    }

    @Test
    void theMoreExactTopicWins() {
        assertEquals(Optional.of(SettingsTopic.PUNISHMENTS), SettingsTopic.of("moderation.notify-staff"));
        assertEquals(Optional.of(SettingsTopic.FREEZE), SettingsTopic.of("moderation.freeze.show-title"));
        assertEquals(Optional.of(SettingsTopic.CHAT_PROTECTION), SettingsTopic.of("chat.protection.caps.percent"));
        // The page of the chat protection does not have these two.
        assertEquals(Optional.of(SettingsTopic.CHAT), SettingsTopic.of("chat.protection.commands"));
        assertEquals(Optional.of(SettingsTopic.CHAT), SettingsTopic.of("chat.protection.keep-violations"));
    }

    @Test
    void anExtensionKeepsASectionOfItsOwn() {
        List<SettingDefinition<?>> settings = List.of(
                SettingDefinition.builder(SettingKey.of("discord", "discord.channel"), SettingTypes.STRING, "").build(),
                SettingDefinition.builder(CoreSettings.LANGUAGE, SettingTypes.STRING, "en_US").build());

        assertEquals(List.of("discord"), List.copyOf(SettingsTopic.others(settings).keySet()));
        assertEquals(List.of(SettingsTopic.LANGUAGE), List.copyOf(SettingsTopic.sorted(settings).keySet()));
    }

    @Test
    void theSwitchOfATopicComesFirst() {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);

        SettingsTopic.sorted(List.copyOf(registry.all())).forEach((topic, settings) -> {
            List<Boolean> switches = settings.stream().map(definition -> definition.key().configPath().endsWith(".enabled")).toList();
            assertEquals(switches.stream().sorted(java.util.Comparator.reverseOrder()).toList(), switches, topic.id());
        });
    }

    /** A row has room for eight, and the last place of the first one is taken by what waits for a restart. */
    @Test
    void everyGroupFitsIntoItsRow() {
        for (SettingsTopic.Group group : SettingsTopic.Group.values()) {
            long topics = Arrays.stream(SettingsTopic.values()).filter(topic -> topic.group() == group).count();
            assertTrue(topics <= (group == SettingsTopic.Group.IMPORTANT ? 7 : 8), group + " has " + topics);
        }
    }

    private static List<String> options() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        try (InputStream in = SettingsTopicTest.class.getClassLoader().getResourceAsStream("config.yml")) {
            config.loadFromString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        return config.getKeys(true).stream().filter(path -> !config.isConfigurationSection(path) && !NOT_OFFERED.contains(path)).toList();
    }
}
