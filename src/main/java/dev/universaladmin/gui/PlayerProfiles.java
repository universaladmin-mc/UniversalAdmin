package dev.universaladmin.gui;

import dev.universaladmin.core.PlayerRef;
import org.bukkit.entity.Player;

/**
 * Opens a player's profile from another built-in module's menu, without
 * knowing the Players module's classes. Provided through the
 * {@link dev.universaladmin.core.ServiceRegistry} while that module is
 * enabled.
 */
public interface PlayerProfiles {

    void openProfile(Player viewer, PlayerRef target);
}
