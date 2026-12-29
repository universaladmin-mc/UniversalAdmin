package dev.universaladmin.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.moderation.ModerationSettings;
import dev.universaladmin.modules.performance.PerformanceSettings;
import dev.universaladmin.modules.players.PlayersSettings;
import dev.universaladmin.modules.server.ServerSettings;
import dev.universaladmin.modules.whitelist.WhitelistSettings;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * The config.yml in the jar has every setting with its default. An option
 * missing there works, but no server owner ever finds it: {@link
 * ConfigCompletion} adds new options to an existing file from this one.
 */
class BundledConfigTest {

    private static final Pattern KEY = Pattern.compile("SettingKey\\.of\\(\\s*\"[^\"]+\",\\s*\"([^\"]+)\"\\s*\\)");

    private static YamlConfiguration bundled() throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        try (InputStream in = BundledConfigTest.class.getClassLoader().getResourceAsStream("config.yml")) {
            config.loadFromString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        return config;
    }

    @Test
    void everySettingIsInTheFile() throws Exception {
        TreeSet<String> paths = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher matcher = KEY.matcher(read(file));
                while (matcher.find()) {
                    paths.add(matcher.group(1));
                }
            }
        }
        assertTrue(paths.size() > 80, "only found " + paths.size() + " settings - has the way they are declared changed?");

        YamlConfiguration config = bundled();
        assertEquals(List.of(), paths.stream().filter(path -> !config.contains(path)).toList(), "missing in config.yml");
    }

    @Test
    void theFileHasTheDefaultsOfTheCode() throws Exception {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        ModerationSettings.registerAll(registry);
        PerformanceSettings.registerAll(registry);
        PlayersSettings.registerAll(registry);
        ServerSettings.registerAll(registry);
        WhitelistSettings.registerAll(registry);

        YamlConfiguration config = bundled();
        for (SettingDefinition<?> definition : registry.all()) {
            String path = definition.key().configPath();
            if (config.contains(path)) {
                assertEquals(definition.defaultValue(), definition.type().parse(config.get(path)), path);
            }
        }
    }

    @Test
    void whatAnUpdateLeavesOffIsAnOptionWithAnotherDefault() throws Exception {
        YamlConfiguration config = bundled();
        for (ConfigCompletion.UpdateValue option : ConfigCompletion.UPDATE_VALUES) {
            Object standard = config.get(option.path());
            assertNotNull(standard, option.path());
            assertEquals(standard.getClass(), option.value().getClass(), option.path());
            assertNotEquals(standard, option.value(), option.path());
        }
    }

    /**
     * The first setting changed in the menu writes the whole file anew. A
     * blank line between two comments makes that shift the second one.
     */
    @Test
    void everyCommentStaysAboveItsOptionWhenTheFileIsSaved() throws Exception {
        String[] lines = bundled().saveToString().split("\n");
        for (int i = 0; i + 1 < lines.length; i++) {
            if (lines[i].stripLeading().startsWith("#") && !lines[i + 1].isBlank()) {
                assertEquals(indentation(lines[i + 1]), indentation(lines[i]), lines[i]);
            }
        }
    }

    private static int indentation(String line) {
        return line.length() - line.stripLeading().length();
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }
}
