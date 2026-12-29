package dev.universaladmin.modules.performance.gui;

import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.localization.GameNames;
import dev.universaladmin.modules.performance.EntityTypeCount;
import dev.universaladmin.modules.performance.PerformancePermissions;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code performance.entities.by-type} - every currently-loaded non-player
 * entity type, the most frequent first. A click shows where the most of them
 * are ({@link PerformanceEntityPlacesPage}); that page can also remove them.
 *
 * <p>Backed by the cached {@link
 * dev.universaladmin.modules.performance.PerformanceSamplingService#entityOverview()},
 * not a fresh scan - {@link #loadItems} just wraps the already-computed list
 * in a completed future to reuse {@link AbstractListGuiPage}'s pagination.
 */
public final class PerformanceEntityByTypePage extends AbstractListGuiPage<EntityTypeCount> {

    public static final GuiPageId ID = GuiPageId.core("performance.entities.by-type");

    private final PerformanceGuiContext ctx;

    public PerformanceEntityByTypePage(PerformanceGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PerformancePermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("performance.gui.entities.by-type-title");
    }

    @Override
    protected CompletableFuture<List<EntityTypeCount>> loadItems(Player viewer) {
        return CompletableFuture.completedFuture(ctx.samplingService().entityOverview().byType());
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("performance.gui.places.none"), text("performance.gui.places.none-hint"));
    }

    @Override
    protected GuiItem render(EntityTypeCount kind) {
        return GuiItem.of(PerformanceIcons.of(kind.type()),
                text("performance.gui.places.count-type", kind.count(), GameNames.arg(GameNames.entity(kind.type()))),
                List.of(text("performance.gui.entities.click-to-find"))).amount(kind.count());
    }

    @Override
    protected void onSelect(GuiClickContext click, EntityTypeCount kind) {
        click.open(new PerformanceEntityPlacesPage(ctx, click.viewer(), kind.type(), null));
    }
}
