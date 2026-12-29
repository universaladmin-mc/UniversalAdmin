package dev.universaladmin.modules.performance.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Pagination;
import dev.universaladmin.modules.performance.PerformancePermissions;
import dev.universaladmin.modules.performance.WorldPerformanceSnapshot;
import dev.universaladmin.player.Whereabouts;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * {@code performance.worlds} - one tile per loaded world from the
 * cached {@link dev.universaladmin.modules.performance.PerformanceSamplingService#worldSnapshots()}
 * (players/loaded chunks/entities); a click shows where its entities are - an already-in-memory list with pages
 * once there are more worlds than slots, the same shape as {@code
 * WorldsHomePage}.
 */
public final class PerformanceWorldsPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("performance.worlds");
    private static final String PAGE_ATTRIBUTE = ID + ".page";

    private final PerformanceGuiContext ctx;

    public PerformanceWorldsPage(PerformanceGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PerformancePermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("performance.gui.worlds.title");
    }

    /** Players, chunks and entities change while you look. */
    @Override
    public boolean live() {
        return true;
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        List<WorldPerformanceSnapshot> worlds = ctx.samplingService().worldSnapshots();

        if (worlds.isEmpty()) {
            view.place(GuiLayout.CENTER_SLOT, GuiItem.of(framework.icons().empty(), text("gui.empty")));
            return;
        }

        Pagination<WorldPerformanceSnapshot> pagination =
                new Pagination<>(worlds, GuiLayout.contentSize(), context.session().intAttribute(PAGE_ATTRIBUTE, 0)).clamped();
        List<WorldPerformanceSnapshot> shown = pagination.currentPageItems();
        for (int i = 0; i < shown.size(); i++) {
            WorldPerformanceSnapshot world = shown.get(i);
            List<Component> lore = List.of(
                    text("performance.gui.worlds.players", players(world, context.viewer())),
                    text("performance.gui.worlds.chunks", world.loadedChunks()),
                    text("performance.gui.worlds.entities", world.entities()),
                    text("performance.gui.worlds.click"));
            view.place(GuiLayout.contentSlot(i), GuiButton.of(
                    GuiItem.of(Material.GRASS_BLOCK, Component.text(world.worldName(), NamedTextColor.GOLD), lore),
                    click -> click.open(new PerformanceEntityPlacesPage(ctx, click.viewer(), null, world.worldName()))), context.viewer());
        }
        if (pagination.maxPage() > 0) {
            renderPaging(view, context.viewer(), pagination);
        }
    }

    /** The measured number has vanished staff in it. */
    private static int players(WorldPerformanceSnapshot measured, Player viewer) {
        World world = Bukkit.getWorld(measured.worldName());
        return world == null ? 0 : Whereabouts.seen(viewer, world.getPlayers());
    }

    private void renderPaging(GuiView view, Player viewer, Pagination<WorldPerformanceSnapshot> pagination) {
        if (pagination.hasPrevious()) {
            view.place(GuiLayout.PREVIOUS_PAGE_SLOT, GuiButton.of(GuiItem.of(framework.icons().previousPage(), text("gui.previous-page")),
                    clickCtx -> showPage(clickCtx, pagination.currentPage() - 1)), viewer);
        }
        view.place(GuiLayout.PAGE_INDICATOR_SLOT, GuiItem.of(framework.icons().pageIndicator(),
                text("gui.page-indicator", pagination.displayPage(), pagination.displayMaxPage())));
        if (pagination.hasNext()) {
            view.place(GuiLayout.NEXT_PAGE_SLOT, GuiButton.of(GuiItem.of(framework.icons().nextPage(), text("gui.next-page")),
                    clickCtx -> showPage(clickCtx, pagination.currentPage() + 1)), viewer);
        }
    }

    private void showPage(GuiClickContext clickCtx, int page) {
        clickCtx.session().setAttribute(PAGE_ATTRIBUTE, page);
        this.open(clickCtx.viewer());
    }
}
