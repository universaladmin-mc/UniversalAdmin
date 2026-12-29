package dev.universaladmin.modules.settings.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingTypes;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The menu offers no lever that does nothing, and calls the settings of an extension by its name. */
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

    @Test
    void theSettingsOfAnExtensionHaveItsName() {
        assertEquals("Vault", name("vault", List.of(module("vault", "economy", "Vault").settingsNamespace("vault")), "vault:vault.timeout"));
        assertEquals("TAB", name("tab", List.of(module("tab", "tab", "TAB")), "tab:tab.nick-group"));
    }

    @Test
    void alsoIfItsModuleDoesNotSayWhichSettingsAreItsOwn() {
        // As the voice chat extension 2.0.0 does it.
        assertEquals("Voice Chat", name("voicechat", List.of(module("voicechat", "simplevoicechat", "Voice Chat")),
                "voicechat:voicechat.silence-vanished"));
        // Only the settings themselves say whose they are.
        assertEquals("Voice Chat", name("voice", List.of(module("voicechat", "simplevoicechat", "Voice Chat")), "voicechat:voice.notices"));
        // The section of another module is not taken by the id of the first one.
        assertEquals("Regions", name("regions", List.of(module("guard", "regions-tool", "Tool"), module("guard", "regions", "Regions")),
                "guard:regions.limit"));
    }

    @Test
    void whatBelongsToNobodyIsCalledAfterItsSection() {
        ModuleDescriptor.Builder one = module("voicechat", "simplevoicechat", "Voice Chat");
        // Two buttons of the same name would not help anybody.
        assertEquals("Voice", name("voice", List.of(one), "voicechat:voice.notices", "voicechat:groups.name"));
        assertEquals("My tools", name("my-tools", List.of(one, module("core", "nick", "Nick")), "core:my-tools.enabled"));
    }

    private static ModuleDescriptor.Builder module(String namespace, String name, String displayName) {
        return ModuleDescriptor.builder(ModuleId.of(namespace, name), displayName);
    }

    private static String name(String section, List<ModuleDescriptor.Builder> modules, String... settings) {
        SettingRegistry registry = new SettingRegistry();
        for (String setting : settings) {
            String[] parts = setting.split(":");
            registry.register(SettingDefinition.builder(SettingKey.of(parts[0], parts[1]), SettingTypes.STRING, "").build());
        }
        ModuleRegistry registered = new ModuleRegistry();
        modules.forEach(module -> registered.register(new Named(module.build())));
        return new SettingsGuiContext(null, null, null, null, null, registry, null, registered).nameOf(section);
    }

    private record Named(ModuleDescriptor descriptor) implements Module {

        @Override
        public void onEnable(ModuleContext context) {
            // only its name counts here
        }
    }
}
