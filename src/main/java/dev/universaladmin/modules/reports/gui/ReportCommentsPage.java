package dev.universaladmin.modules.reports.gui;

import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportComment;
import dev.universaladmin.modules.reports.ReportsPermissions;
import dev.universaladmin.modules.reports.action.HandleReportActions;
import dev.universaladmin.modules.reports.action.ReportActionIds;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Every comment staff left on a report, in full, the first one first - and the way to write another. */
final class ReportCommentsPage extends AbstractListGuiPage<ReportComment> {

    private static final GuiPageId ID = GuiPageId.core("reports.comments");

    private final ReportsGuiContext ctx;
    private final Report report;
    private final long reportId;

    ReportCommentsPage(ReportsGuiContext ctx, Report report) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.report = report;
        this.reportId = report.id();
    }

    /** What the team says about a report is not for whoever it is about, though they may look at the report itself. */
    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ReportsPermissions.VIEW) && !ctx.reports().isTheirOwn(report, viewer.getUniqueId());
    }

    @Override
    protected Component title(Player viewer) {
        return text("reports.gui.comments.title", Long.toString(reportId));
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        context.view().place(GuiLayout.TOOL_RIGHT_3, new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("reports.gui.comments.write")),
                ReportsPermissions.MANAGE, click -> write(ctx, click.viewer(), reportId, () -> this.open(click.viewer()))), context.viewer());
    }

    @Override
    protected CompletableFuture<List<ReportComment>> loadItems(Player viewer) {
        return ctx.comments().of(reportId);
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("reports.gui.comments.empty"), text("reports.gui.comments.hint"));
    }

    @Override
    protected GuiItem render(ReportComment comment) {
        List<Component> lore = new ArrayList<>(GuiLore.wrap(Component.text(comment.text(), NamedTextColor.WHITE)));
        lore.add(Component.empty());
        lore.add(text("reports.gui.field.created", Dates.dateTime(messages, comment.createdAt()), ctx.ago(comment.createdAt())));
        return GuiItem.of(Material.PAPER, Component.text(comment.authorName(), NamedTextColor.GOLD), lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, ReportComment comment) {
        // Everything there is to read is on the item.
    }

    static void write(ReportsGuiContext ctx, Player viewer, long reportId, Runnable afterwards) {
        GuiForm.builder(ctx.text("reports.gui.comments.write-title", Long.toString(reportId)))
                .multilineText("text", ctx.text("reports.gui.comments.prompt"), "", HandleReportActions.MAX_COMMENT, 4)
                .open(viewer, ctx.text("gui.save"), ctx.text("gui.cancel"), response -> {
                    String typed = response.textOrNull("text");
                    if (typed == null) {
                        afterwards.run();
                    } else {
                        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), ctx.messages(), viewer, ReportActionIds.COMMENT,
                                new HandleReportActions.CommentInput(reportId, typed), null, afterwards);
                    }
                }, afterwards);
    }
}
