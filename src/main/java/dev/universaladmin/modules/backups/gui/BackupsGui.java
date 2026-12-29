package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.core.PlayerRef;
import org.bukkit.entity.Player;

/** Opens the pages of the module from outside the GUI package - used by {@code /admin backups}. */
public final class BackupsGui {

    private final BackupsGuiContext ctx;

    public BackupsGui(BackupsGuiContext ctx) {
        this.ctx = ctx;
    }

    public void openEverybody(Player viewer) {
        new BackupListPage(ctx).open(viewer);
    }

    public void openPlayer(Player viewer, PlayerRef target) {
        new BackupListPage(ctx, target).open(viewer);
    }
}
