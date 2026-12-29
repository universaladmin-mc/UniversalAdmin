package dev.universaladmin.modules.reports.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSession;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportFilter;
import dev.universaladmin.modules.reports.ReportNames;
import dev.universaladmin.modules.reports.ReportStatus;
import dev.universaladmin.modules.reports.ReportsPermissions;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * A list of reports: the open ones, one's own, those nobody handles, or every
 * recent one (the {@code /admin} menu entry) - or every report about one
 * player (from their profile). Open ones are in the order they are worked
 * through, whoever waits longest first. Click a report for its detail page.
 */
public final class ReportListPage extends AbstractListGuiPage<Report> {

    public static final GuiPageId ID = GuiPageId.core("reports.home");

    private static final int LIMIT = 500;
    private static final String FILTER = ID + ".filter";

    private static final Map<ReportFilter, Integer> TABS = new EnumMap<>(Map.of(
            ReportFilter.OPEN, GuiLayout.TOOL_LEFT_1,
            ReportFilter.MINE, GuiLayout.TOOL_LEFT_2,
            ReportFilter.FREE, GuiLayout.TOOL_LEFT_3,
            ReportFilter.ALL, GuiLayout.TOOL_RIGHT_3));

    private final ReportsGuiContext ctx;
    private final PlayerRef target;

    /** The open-reports home page. */
    public ReportListPage(ReportsGuiContext ctx) {
        this(ctx, null);
    }

    /** Every report about {@code target}, or the home page if {@code target} is {@code null}. */
    public ReportListPage(ReportsGuiContext ctx, PlayerRef target) {
        super(target == null ? ID : GuiPageId.core("reports.about"), ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.target = target;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ReportsPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return target == null ? text("reports.gui.list.title") : text("reports.gui.list.title-about", target.name());
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        if (target != null) {
            return;
        }
        Player viewer = context.viewer();
        ReportFilter active = filter(context.session());
        TABS.forEach((filter, slot) -> context.view().place(slot, tab(filter, filter == active, text("reports.gui.list.filter." + key(filter))), viewer));
        ctx.reports().waiting(LIMIT).thenAccept(waiting -> ctx.scheduler().runOnMainThread(() -> {
            if (!context.view().isOpenFor(viewer)) {
                return;
            }
            TABS.forEach((filter, slot) -> {
                if (filter != ReportFilter.ALL) {
                    int count = filter.of(waiting, viewer.getUniqueId()).size();
                    GuiButton tab = tab(filter, filter == active, text("reports.gui.list.filter-count." + key(filter), count));
                    context.view().place(slot, tab.withItem(tab.item().amount(count)), viewer);
                }
            });
        }));
    }

    private GuiButton tab(ReportFilter filter, boolean active, Component name) {
        Material material = switch (filter) {
            case OPEN -> Material.BELL;
            case MINE -> Material.NAME_TAG;
            case FREE -> Material.PAPER;
            case ALL -> Material.BOOKSHELF;
        };
        return GuiButton.of(GuiItem.of(material, name, List.of(text(active ? "reports.gui.list.filter-active" : "reports.gui.list.filter-hint"))).glint(active),
                click -> {
                    click.session().setAttribute(FILTER, filter);
                    // Page 3 of one filter means nothing in another.
                    click.session().setAttribute(ID + ".page", 0);
                    this.open(click.viewer());
                });
    }

    @Override
    protected CompletableFuture<List<Report>> loadItems(Player viewer) {
        return found(viewer).thenCompose(reports -> ctx.scheduler().supplyOnMainThread(() ->
                reports.stream().map(report -> ReportNames.asKnown(report, viewer, target)).toList()));
    }

    private CompletableFuture<List<Report>> found(Player viewer) {
        if (target != null) {
            return ctx.reports().about(target.id(), LIMIT);
        }
        ReportFilter filter = filter(ctx.framework().sessions().sessionFor(viewer.getUniqueId()));
        return filter == ReportFilter.ALL ? ctx.reports().recent(LIMIT)
                : ctx.reports().waiting(LIMIT).thenApply(waiting -> filter.of(waiting, viewer.getUniqueId()));
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        if (target != null) {
            return nothingHere(text("reports.gui.list.empty.about", target.name()), text("reports.gui.list.empty.hint"));
        }
        String key = key(filter(ctx.framework().sessions().sessionFor(viewer.getUniqueId())));
        return nothingHere(text("reports.gui.list.empty." + key), text("reports.gui.list.empty.hint"));
    }

    @Override
    protected GuiItem render(Report report) {
        List<Component> lore = new ArrayList<>(GuiLore.wrap(text("reports.gui.field.reason", report.reason())));
        lore.add(text("reports.gui.field.reporter", report.reporterName()));
        if (report.status() != ReportStatus.OPEN) {
            lore.add(text("reports.gui.field.age", ctx.ago(report.createdAt())));
        }
        if (report.server() != null) {
            lore.add(text("reports.gui.field.server", report.server()));
        }
        lore.add(text("reports.gui.list.open-hint"));
        return GuiItem.of(iconFor(report.status()),
                text("reports.gui.list.entry", Long.toString(report.id()), report.targetName()).append(ctx.state(report)), lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, Report report) {
        context.open(new ReportDetailPage(ctx, report.id(), target));
    }

    static Material iconFor(ReportStatus status) {
        return switch (status) {
            case OPEN -> Material.BELL;
            case CLAIMED -> Material.CLOCK;
            case RESOLVED -> Material.LIME_DYE;
            case REJECTED -> Material.GRAY_DYE;
        };
    }

    private static ReportFilter filter(GuiSession session) {
        return session.attribute(FILTER).filter(ReportFilter.class::isInstance).map(ReportFilter.class::cast).orElse(ReportFilter.OPEN);
    }

    private static String key(ReportFilter filter) {
        return filter.name().toLowerCase(Locale.ROOT);
    }
}
