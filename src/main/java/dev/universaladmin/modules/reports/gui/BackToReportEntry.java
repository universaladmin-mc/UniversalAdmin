package dev.universaladmin.modules.reports.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.modules.reports.ReportsPermissions;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** "Back to report #9" on the profile of the player it is about - for whoever was just looking at that report. */
public final class BackToReportEntry implements PlayerMenuEntry {

    private final ReportsGuiContext ctx;

    public BackToReportEntry(ReportsGuiContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public String id() {
        return "core:reports.back";
    }

    @Override
    public PermissionNode permission() {
        return ReportsPermissions.VIEW;
    }

    @Override
    public boolean visible(Player viewer, PlayerRef target) {
        return ctx.visits().reportAbout(viewer.getUniqueId(), target.id()).isPresent();
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        long report = ctx.visits().reportAbout(viewer.getUniqueId(), target.id()).orElse(0L);
        return GuiItem.of(Material.BELL, ctx.text("reports.gui.back", Long.toString(report)), List.of(ctx.text("reports.gui.back-lore")));
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        ctx.visits().reportAbout(context.viewer().getUniqueId(), target.id())
                .ifPresent(report -> new ReportDetailPage(ctx, report).open(context.viewer()));
    }
}
