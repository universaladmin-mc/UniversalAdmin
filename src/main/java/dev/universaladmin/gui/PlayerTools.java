package dev.universaladmin.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.permission.PermissionNode;
import org.bukkit.entity.Player;

/**
 * What the Players module does for the other built-in modules, e.g. the
 * Staff Mode tools: a service, absent while that module is disabled. Each
 * method checks the viewer's permission and tells them if it is missing.
 */
public interface PlayerTools {

    /** What {@link #openProfile} asks for - for a button that leads there. */
    PermissionNode VIEW_PROFILE = PermissionNode.core("players.view");

    /** What {@link #goTo} and {@link #bring} ask for. */
    PermissionNode TELEPORT = PermissionNode.core("players.teleport");

    /** What {@link #openInventory} asks for. */
    PermissionNode VIEW_INVENTORY = PermissionNode.core("players.inventory.view");

    void openProfile(Player viewer, PlayerRef target);

    /** From a button of a page: "back" on the profile leads to that page again. */
    default void openProfile(GuiClickContext click, PlayerRef target) {
        remember(click);
        openProfile(click.viewer(), target);
    }

    /** The live inventory; the target has to be online. */
    void openInventory(Player viewer, PlayerRef target);

    /** From a button of a page: "back" in the inventory leads to that page again. */
    default void openInventory(GuiClickContext click, PlayerRef target) {
        remember(click);
        openInventory(click.viewer(), target);
    }

    private static void remember(GuiClickContext click) {
        GuiPage from = click.page();
        click.session().pushHistory(() -> from.open(click.viewer()));
    }

    /** The live ender chest; the target has to be online. */
    void openEnderChest(Player viewer, PlayerRef target);

    /** Teleports {@code viewer} to {@code target}. */
    void goTo(Player viewer, PlayerRef target);

    /** Teleports {@code target} to {@code viewer}. */
    void bring(Player viewer, PlayerRef target);
}
