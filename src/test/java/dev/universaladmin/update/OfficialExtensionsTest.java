package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.papermc.paper.plugin.configuration.PluginMeta;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

/** Which installed plugins are taken for an extension of this project without having said so. */
class OfficialExtensionsTest {

    private static final Path JAR = Path.of("some.jar");

    private static Plugin plugin(String name, String mainClass, boolean enabled) {
        PluginMeta meta = mock(PluginMeta.class);
        when(meta.getMainClass()).thenReturn(mainClass);
        when(meta.getVersion()).thenReturn("1.0.0");
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        when(plugin.getPluginMeta()).thenReturn(meta);
        when(plugin.isEnabled()).thenReturn(enabled);
        return plugin;
    }

    private static List<UpdateTarget> among(Plugin... plugins) {
        return OfficialExtensions.among(plugins, plugin -> Optional.of(JAR));
    }

    @Test
    void oneThatSwitchedItselfOffIsFoundWithItsRepository() {
        assertEquals(List.of(new UpdateTarget("UniversalAdminVault", "universaladmin-mc/universaladmin-vault", "universaladmin-vault-",
                        "1.0.0", JAR, false, true)),
                among(plugin("Vault", "net.milkbowl.vault.Vault", true),
                        plugin("UniversalAdminVault", "dev.universaladmin.vault.VaultPlugin", false)));
        assertTrue(among(plugin("UniversalAdminTAB", "dev.universaladmin.tab.TabPlugin", true)).getFirst().running());
    }

    @Test
    void theNameAloneIsNotEnough() {
        assertEquals(List.of(), among(
                plugin("UniversalAdminVault", "com.example.vault.VaultPlugin", false),
                plugin("UniversalAdminVault", "dev.universaladmin.vaultother.VaultPlugin", false),
                plugin("SomethingElse", "dev.universaladmin.vault.VaultPlugin", false)));
    }

    /** Its jar has another name than its repository. */
    @Test
    void placeholders() {
        UpdateTarget placeholders = among(plugin("UniversalAdminPlaceholders",
                "dev.universaladmin.placeholders.PlaceholdersPlugin", false)).getFirst();

        assertEquals("universaladmin-mc/universaladmin-placeholders", placeholders.repository());
        assertEquals("universaladmin-placeholderapi-", placeholders.assetPrefix());
    }

    @Test
    void withoutItsJarItCannotBeUpdated() {
        assertEquals(List.of(), OfficialExtensions.among(
                new Plugin[] {plugin("UniversalAdminTAB", "dev.universaladmin.tab.TabPlugin", false)}, plugin -> Optional.empty()));
    }

    @Test
    void onlyRepositoriesOfThisProjectAreOfficial() {
        assertEquals(Optional.of("universaladmin-tab"), OfficialExtensions.idOf("UniversalAdmin-MC/universaladmin-tab"));
        assertEquals(Optional.empty(), OfficialExtensions.idOf(UpdateTargets.CORE_REPOSITORY));
        assertEquals(Optional.empty(), OfficialExtensions.idOf("someone/universaladmin-tab"));
    }
}
