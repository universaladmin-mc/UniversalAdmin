package dev.universaladmin.e2e.groups;

import java.util.List;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Only on the server the screenshots are taken on: takes the place of a permission plugin. Its {@code config.yml} has the
 * groups of every player, the main one first, and a prefix for each group. Nothing can be changed through Vault.
 */
public final class GroupsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        Groups groups = new Groups();
        getServer().getServicesManager().register(Permission.class, groups, this, ServicePriority.Highest);
        getServer().getServicesManager().register(Chat.class, new Prefixes(groups), this, ServicePriority.Highest);
    }

    private List<String> groupsOf(String player) {
        return getConfig().getStringList("players." + player);
    }

    private final class Groups extends Permission {

        @Override public String getName() { return GroupsPlugin.this.getName(); }
        @Override public boolean isEnabled() { return GroupsPlugin.this.isEnabled(); }
        @Override public boolean hasSuperPermsCompat() { return true; }
        @Override public boolean hasGroupSupport() { return true; }
        @Override public String[] getGroups() { return getConfig().getConfigurationSection("prefixes").getKeys(false).toArray(String[]::new); }
        @Override public String[] getPlayerGroups(String world, String player) { return groupsOf(player).toArray(String[]::new); }
        @Override public String getPrimaryGroup(String world, String player) { return groupsOf(player).stream().findFirst().orElse(null); }
        @Override public boolean playerInGroup(String world, String player, String group) { return groupsOf(player).contains(group); }
        @Override public boolean playerHas(String world, String player, String permission) { return false; }
        @Override public boolean playerAdd(String world, String player, String permission) { return false; }
        @Override public boolean playerRemove(String world, String player, String permission) { return false; }
        @Override public boolean groupHas(String world, String group, String permission) { return false; }
        @Override public boolean groupAdd(String world, String group, String permission) { return false; }
        @Override public boolean groupRemove(String world, String group, String permission) { return false; }
        @Override public boolean playerAddGroup(String world, String player, String group) { return false; }
        @Override public boolean playerRemoveGroup(String world, String player, String group) { return false; }
    }

    private final class Prefixes extends Chat {

        private Prefixes(Permission permission) {
            super(permission);
        }

        @Override public String getName() { return GroupsPlugin.this.getName(); }
        @Override public boolean isEnabled() { return GroupsPlugin.this.isEnabled(); }
        @Override public String getGroupPrefix(String world, String group) { return getConfig().getString("prefixes." + group); }
        @Override public String getPlayerPrefix(String world, String player) { return groupsOf(player).stream().findFirst().map(group -> getGroupPrefix(world, group)).orElse(null); }
        @Override public String getPlayerSuffix(String world, String player) { return null; }
        @Override public String getGroupSuffix(String world, String group) { return null; }
        @Override public void setPlayerPrefix(String world, String player, String prefix) { }
        @Override public void setPlayerSuffix(String world, String player, String suffix) { }
        @Override public void setGroupPrefix(String world, String group, String prefix) { }
        @Override public void setGroupSuffix(String world, String group, String suffix) { }
        @Override public int getPlayerInfoInteger(String world, String player, String node, int fallback) { return fallback; }
        @Override public int getGroupInfoInteger(String world, String group, String node, int fallback) { return fallback; }
        @Override public double getPlayerInfoDouble(String world, String player, String node, double fallback) { return fallback; }
        @Override public double getGroupInfoDouble(String world, String group, String node, double fallback) { return fallback; }
        @Override public boolean getPlayerInfoBoolean(String world, String player, String node, boolean fallback) { return fallback; }
        @Override public boolean getGroupInfoBoolean(String world, String group, String node, boolean fallback) { return fallback; }
        @Override public String getPlayerInfoString(String world, String player, String node, String fallback) { return fallback; }
        @Override public String getGroupInfoString(String world, String group, String node, String fallback) { return fallback; }
        @Override public void setPlayerInfoInteger(String world, String player, String node, int value) { }
        @Override public void setGroupInfoInteger(String world, String group, String node, int value) { }
        @Override public void setPlayerInfoDouble(String world, String player, String node, double value) { }
        @Override public void setGroupInfoDouble(String world, String group, String node, double value) { }
        @Override public void setPlayerInfoBoolean(String world, String player, String node, boolean value) { }
        @Override public void setGroupInfoBoolean(String world, String group, String node, boolean value) { }
        @Override public void setPlayerInfoString(String world, String player, String node, String value) { }
        @Override public void setGroupInfoString(String world, String group, String node, String value) { }
    }
}
