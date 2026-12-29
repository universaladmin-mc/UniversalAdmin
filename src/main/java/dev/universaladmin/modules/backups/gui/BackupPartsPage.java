package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Restoring only a part of a backup - inventory, ender chest or experience.
 * For a backup of another server of the network also "everything, but here".
 */
final class BackupPartsPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("backups.parts");
    private static final int FIRST_SLOT = 19;

    private final BackupsGuiContext ctx;
    private final BackupService.Loaded backup;

    BackupPartsPage(BackupsGuiContext ctx, BackupService.Loaded backup) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.backup = backup;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, BackupsPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("backups.gui.parts.title", backup.summary().playerName(), String.valueOf(backup.summary().id()));
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        BackupSummary summary = backup.summary();
        button(context, FIRST_SLOT, Material.CHEST, RestoreScope.INVENTORY, false, summary.counts().slots() == 0
                ? text("backups.gui.field.items-none")
                : text("backups.gui.field.items", String.valueOf(summary.counts().items()), String.valueOf(summary.counts().slots())));
        button(context, FIRST_SLOT + 2, Material.ENDER_CHEST, RestoreScope.ENDER_CHEST, false,
                text("backups.gui.field.ender-chest", String.valueOf(summary.counts().enderSlots())));
        button(context, FIRST_SLOT + 4, Material.EXPERIENCE_BOTTLE, RestoreScope.EXPERIENCE, false,
                text("backups.gui.field.level", String.valueOf(summary.vitals().level())));
        if (!ctx.restores().here(summary.place().server())) {
            button(context, FIRST_SLOT + 6, Material.ENDER_EYE, RestoreScope.EVERYTHING, true,
                    text("backups.gui.field.server", summary.place().server()));
        }
    }

    private void button(GuiRenderContext context, int slot, Material icon, RestoreScope scope, boolean onThisServer, Component inside) {
        // Afterwards the backup itself is shown again: it counts the restore, or shows that it waits.
        RestoreDialog dialog = new RestoreDialog(ctx, backup, new BackupDetailPage(ctx, backup.summary(), scope == RestoreScope.ENDER_CHEST));
        List<Component> lore = new ArrayList<>();
        lore.add(inside);
        lore.addAll(dialog.lines(scope));
        if (onThisServer) {
            lore.add(text("backups.gui.parts.here-hint"));
        }
        Component name = onThisServer ? text("backups.gui.parts.here") : text("backups.gui.parts." + scope.key());
        context.view().place(GuiLayout.contentSlot(slot - GuiLayout.CONTENT_START_SLOT), new GuiButton(GuiItem.of(icon, name, lore),
                BackupsPermissions.RESTORE, click -> dialog.confirm(click.viewer(), scope, onThisServer))
                .against(BackupActionIds.RESTORE, ActionTarget.player(backup.summary().playerId(), backup.summary().playerName())),
                context.viewer());
    }
}
