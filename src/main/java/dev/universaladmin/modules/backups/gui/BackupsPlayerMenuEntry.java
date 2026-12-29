package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** "Inventory backups" on a player's profile, online or not. */
public final class BackupsPlayerMenuEntry implements PlayerMenuEntry {

    private final BackupsGuiContext ctx;

    public BackupsPlayerMenuEntry(BackupsGuiContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public String id() {
        return "core:backups.of";
    }

    @Override
    public PlayerMenuGroup group() {
        return PlayerMenuGroup.VIEW;
    }

    @Override
    public int order() {
        return 40;
    }

    @Override
    public PermissionNode permission() {
        return BackupsPermissions.VIEW;
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        return GuiItem.of(Material.RECOVERY_COMPASS, ctx.texts().text("backups.gui.profile-button"),
                List.of(ctx.texts().text("backups.gui.profile-button-hint")));
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        context.open(new BackupListPage(ctx, target));
    }
}
