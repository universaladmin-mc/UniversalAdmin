package dev.universaladmin.modules.players.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.players.PlayerPermissions;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.action.TeleportInput;
import dev.universaladmin.modules.players.action.TeleportKind;
import dev.universaladmin.permission.PermissionNode;
import org.bukkit.entity.Player;

/**
 * Opens the Players module's per-player pages from outside the GUI package -
 * e.g. {@code /admin player <name>} or {@code /admin invsee <name>} - without
 * exposing the package-private {@link PlayerGuiContext}. Other modules know
 * it as {@link PlayerTools}.
 */
public final class PlayersGui implements PlayerTools {

    private final PlayerGuiContext ctx;

    PlayersGui(PlayerGuiContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public void openProfile(Player viewer, PlayerRef target) {
        open(viewer, PlayerPermissions.VIEW, new PlayerProfilePage(ctx, target.id(), target.name()));
    }

    @Override
    public void openInventory(Player viewer, PlayerRef target) {
        open(viewer, PlayerPermissions.INVENTORY_VIEW, new PlayerInventoryPage(ctx, target.id(), target.name()));
    }

    @Override
    public void openEnderChest(Player viewer, PlayerRef target) {
        open(viewer, PlayerPermissions.ENDERCHEST_VIEW, new PlayerEnderChestPage(ctx, target.id(), target.name()));
    }

    @Override
    public void goTo(Player viewer, PlayerRef target) {
        teleport(viewer, TeleportKind.ADMIN_TO_PLAYER, target);
    }

    @Override
    public void bring(Player viewer, PlayerRef target) {
        teleport(viewer, TeleportKind.BRING_TO_ADMIN, target);
    }

    private void open(Player viewer, PermissionNode permission, GuiPage page) {
        if (viewer.hasPermission(permission.value())) {
            page.open(viewer);
        } else {
            viewer.sendMessage(ComponentMessages.render(ctx.messages().get(viewer, MessageKey.of("error.no-permission"))));
        }
    }

    private void teleport(Player viewer, TeleportKind kind, PlayerRef target) {
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), ctx.messages(), viewer, target,
                PlayerActionIds.TELEPORT, TeleportInput.of(kind, target.id()), null, () -> { });
    }
}
