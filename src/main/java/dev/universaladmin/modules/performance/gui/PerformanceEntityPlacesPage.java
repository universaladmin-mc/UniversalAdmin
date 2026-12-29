package dev.universaladmin.modules.performance.gui;

import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.localization.GameNames;
import dev.universaladmin.modules.performance.EntityPlaces;
import dev.universaladmin.modules.performance.EntityTypeCount;
import dev.universaladmin.modules.performance.PerformancePermissions;
import dev.universaladmin.modules.performance.PerformanceSamplingService.ClearPreview;
import dev.universaladmin.modules.performance.action.ClearEntitiesAction;
import dev.universaladmin.modules.performance.action.ClearEntitiesInput;
import dev.universaladmin.modules.performance.action.TeleportToEntitiesAction;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

/**
 * The places with the most entities, of one kind or of all: first look what
 * it is, one click takes you there. Removing a kind is a button of its own.
 * Counted when the page opens - so it is right, and only somebody who asks
 * makes the server count.
 */
public final class PerformanceEntityPlacesPage extends AbstractListGuiPage<EntityPlaces.Place> {

    public static final GuiPageId ID = GuiPageId.core("performance.entities.places");

    /** As many kinds as are named below a place. */
    private static final int KINDS = 5;

    private final PerformanceGuiContext ctx;
    private final EntityType type;
    private final String world;
    private final boolean mayTeleport;

    /**
     * @param viewer for whom: without the permission to teleport they only read where the places are
     * @param type   one kind only, {@code null} for all that move
     * @param world  one world only, {@code null} for all
     */
    PerformanceEntityPlacesPage(PerformanceGuiContext ctx, Player viewer, EntityType type, String world) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.type = type;
        this.world = world;
        this.mayTeleport = viewer.hasPermission(PerformancePermissions.TELEPORT.value());
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PerformancePermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        if (type != null) {
            return text("performance.gui.places.title-type", GameNames.arg(GameNames.entity(type)));
        }
        return world != null ? text("performance.gui.places.title-world", world) : text("performance.gui.places.title");
    }

    @Override
    protected CompletableFuture<List<EntityPlaces.Place>> loadItems(Player viewer) {
        return CompletableFuture.completedFuture(ctx.samplingService().places(type, world, GuiLayout.contentSize()));
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("performance.gui.places.none"), text("performance.gui.places.none-hint"));
    }

    @Override
    protected GuiItem render(EntityPlaces.Place place) {
        EntityTypeCount most = place.types().getFirst();
        List<Component> lore = new ArrayList<>();
        lore.add(text("performance.gui.places.at", place.world(), place.x(), place.y(), place.z()));
        if (type == null) {
            place.types().stream().limit(KINDS).forEach(kind ->
                    lore.add(text("performance.gui.places.kind", kind.count(), GameNames.arg(GameNames.entity(kind.type())))));
            if (place.types().size() > KINDS) {
                lore.add(text("performance.gui.places.more-kinds", place.types().size() - KINDS));
            }
        }
        if (mayTeleport) {
            lore.add(text("performance.gui.places.teleport"));
        }
        return GuiItem.of(PerformanceIcons.of(most.type()), type == null ? text("performance.gui.places.count", place.count())
                : text("performance.gui.places.count-type", place.count(), GameNames.arg(GameNames.entity(type))), lore).amount(place.count());
    }

    @Override
    protected void onSelect(GuiClickContext click, EntityPlaces.Place place) {
        Player viewer = click.viewer();
        if (!mayTeleport) {
            return;
        }
        viewer.closeInventory();
        PerformanceGuiActions.runAction(ctx, viewer, TeleportToEntitiesAction.ID,
                new TeleportToEntitiesAction.Input(place.world(), place.x(), place.y(), place.z()), () -> { });
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        if (type == null || !context.viewer().hasPermission(PerformancePermissions.ENTITY_CLEAR.value())) {
            return;
        }
        Object name = GameNames.arg(GameNames.entity(type));
        int count = ctx.samplingService().previewClear(EnumSet.of(type), null).count();
        GuiButton remove = GuiButton.of(GuiItem.of(Material.LAVA_BUCKET, text("performance.gui.places.remove", count, name),
                wrapped("performance.gui.entities.stays")), click -> ask(click.viewer()));
        context.view().place(GuiLayout.TOOL_LEFT_1, ctx.samplingService().isProtected(type)
                ? remove.unavailable(text("performance.gui.entities.protected"))
                : count == 0 ? remove.unavailable(text("performance.gui.places.all-stay")) : remove, context.viewer());
    }

    /** Counted again: the page may have been open for a while. */
    private void ask(Player viewer) {
        ClearPreview preview = ctx.samplingService().previewClear(EnumSet.of(type), null);
        Object name = GameNames.arg(GameNames.entity(type));
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text("performance.gui.entities.clear-type", name))
                .line(text("performance.gui.entities.clear-type-confirm", preview.count(), name));
        PerformanceGuiActions.warnOfLasting(question, preview, messages);
        question.line(text("performance.gui.entities.stays"))
                .danger(ConfirmationDialog.DangerLevel.DANGEROUS).icon(PerformanceIcons.of(type))
                .confirmLabel(text("performance.gui.entities.clear-confirm", preview.count()))
                .open(viewer, framework, messages, confirmed -> PerformanceGuiActions.<ClearEntitiesInput>runAction(
                        ctx, viewer, ClearEntitiesAction.ID, new ClearEntitiesInput(EnumSet.of(type), null), () -> this.open(viewer)));
    }
}
