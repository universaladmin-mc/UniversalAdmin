package dev.universaladmin.e2e;

import dev.universaladmin.core.UniversalAdminProvider;
import org.bukkit.plugin.java.JavaPlugin;

/** An extension that does nothing but name the repository its updates come from. */
public final class ExtensionPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        UniversalAdminProvider.get().extensions().updatesFrom(this, "e2e/extension", "e2e-extension-");
        getLogger().info("Version " + getPluginMeta().getVersion() + " runs.");
    }
}
