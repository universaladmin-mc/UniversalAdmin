package dev.universaladmin.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class ApiVersionTest {

    @Test
    void theApiHasThePluginsVersionWithoutTheLastNumber() throws Exception {
        YamlConfiguration plugin = new YamlConfiguration();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("plugin.yml")) {
            plugin.loadFromString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        String[] version = plugin.getString("version").split("[.-]");

        assertEquals(version[0] + "." + version[1], UniversalAdminProvider.API_VERSION);
    }

    @Test
    void supportsComparesNumbersNotText() {
        assertTrue(UniversalAdminProvider.supports("1.9"));
        assertTrue(UniversalAdminProvider.supports(UniversalAdminProvider.API_VERSION));
        assertFalse(UniversalAdminProvider.supports("99.0"));
        assertFalse(UniversalAdminProvider.supports("2.99"));
        assertThrows(IllegalArgumentException.class, () -> UniversalAdminProvider.supports("2"));
    }
}
