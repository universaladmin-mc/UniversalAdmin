package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** "A restore is waiting for this player" - everybody who sees backups sees it; who may restore calls it off with a click. */
final class WaitingRestoreButton {

    private WaitingRestoreButton() {
    }

    static GuiButton of(BackupsGuiContext ctx, Player viewer, RestoreOrder order, GuiPage page) {
        boolean mayCancel = viewer.hasPermission(BackupsPermissions.RESTORE.value())
                && ctx.actionExecutor().objection(GuiActions.contextFor(viewer), BackupActionIds.CANCEL_WAITING,
                        ActionTarget.player(order.playerId(), order.playerName())).isEmpty();
        List<Component> lore = new ArrayList<>(ctx.texts().describe(order, ctx.restores().waitsFor(order, viewer.getUniqueId())));
        if (mayCancel) {
            lore.add(ctx.texts().text("backups.gui.waiting.cancel-hint"));
        }
        GuiItem item = GuiItem.of(Material.CLOCK, ctx.texts().text("backups.gui.waiting.title"), lore);
        return !mayCancel ? GuiButton.display(item) : GuiButton.of(item, click -> GuiActions.runAndReport(
                ctx.actionExecutor(), ctx.scheduler(), ctx.messages(), click.viewer(),
                BackupActionIds.CANCEL_WAITING, order, null, () -> page.open(click.viewer())));
    }
}
