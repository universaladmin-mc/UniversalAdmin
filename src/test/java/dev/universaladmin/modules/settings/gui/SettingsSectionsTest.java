package dev.universaladmin.modules.settings.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingRegistry;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The menu offers no lever that does nothing. */
class SettingsSectionsTest {

    @Test
    void whatHasNoEffectIsNotOffered() {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        List<String> offered = new SettingsGuiContext(null, null, null, null, null, registry, null, null).sections().values().stream()
                .flatMap(List::stream).map(SettingDefinition::key).map(key -> key.configPath()).toList();

        // Only the start value of a fresh installation: switching it here locked nobody out.
        assertFalse(offered.contains("maintenance.enabled"));
        assertFalse(offered.contains("web.enabled"));
        assertTrue(offered.contains("maintenance.kick-message"));
        assertTrue(offered.contains("modules.nick"));
    }
}
