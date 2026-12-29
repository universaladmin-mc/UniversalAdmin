package dev.universaladmin.e2e;

import dev.universaladmin.core.UniversalAdminProvider;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * An extension that does nothing but name the repository its updates come from, the website in its plugin.yml. One with
 * the description "switched off" does what the real ones do when something they need is missing: it switches itself off
 * before that. One with "names no repository" leaves only that out.
 */
public final class ExtensionPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        if ("switched off".equals(getPluginMeta().getDescription())) {
            getLogger().warning("Something is missing, so it switches itself off.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (!"names no repository".equals(getPluginMeta().getDescription())) {
            String repository = getPluginMeta().getWebsite().substring("https://github.com/".length());
            UniversalAdminProvider.get().extensions().updatesFrom(this, repository, repository.split("/")[1] + "-");
        }
        getLogger().info("Version " + getPluginMeta().getVersion() + " runs.");
    }
}
