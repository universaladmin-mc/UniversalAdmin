package dev.universaladmin.modules.performance.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.modules.performance.EntityGroup;
import dev.universaladmin.modules.performance.PerformancePermissions;
import dev.universaladmin.modules.performance.PerformanceSamplingService.ClearPreview;
import dev.universaladmin.modules.performance.action.ClearEntitiesAction;
import dev.universaladmin.modules.performance.action.ClearEntitiesInput;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code performance.entities} - a row to look (by kind, by world, where the
 * most are) and, for {@link PerformancePermissions#ENTITY_CLEAR} holders, a
 * row to clear up: one button per {@link EntityGroup} with what would go in
 * its name and what stays below it. A single kind is removed on {@link
 * PerformanceEntityPlacesPage}.
 */
public final class PerformanceEntityOverviewPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("performance.entities");

    private final PerformanceGuiContext ctx;

    public PerformanceEntityOverviewPage(PerformanceGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PerformancePermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("performance.gui.entities.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();

        GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("performance.gui.entities.row.look"), List.of(
                GuiButton.display(GuiItem.of(Material.SPAWNER, text("performance.gui.entities.total", ctx.samplingService().entityOverview().totalEntities()))),
                GuiButton.of(GuiItem.of(Material.BOOK, text("performance.gui.entities.by-type"),
                        List.of(text("performance.gui.entities.by-type-lore"), text("gui.hint.open"))),
                        click -> click.open(new PerformanceEntityByTypePage(ctx))),
                GuiButton.of(GuiItem.of(Material.FILLED_MAP, text("performance.gui.entities.by-world"),
                        List.of(text("performance.gui.entities.by-world-lore"), text("gui.hint.open"))),
                        click -> click.open(new PerformanceWorldsPage(ctx))),
                GuiButton.of(GuiItem.of(Material.LODESTONE, text("performance.gui.places.title-button"),
                        List.of(text("performance.gui.places.title-lore"), text("gui.hint.open"))),
                        click -> click.open(new PerformanceEntityPlacesPage(ctx, click.viewer(), null, null)))));

        if (viewer.hasPermission(PerformancePermissions.ENTITY_CLEAR.value())) {
            Map<EntityGroup, Integer> counts = ctx.samplingService().clearable();
            List<GuiButton> groups = new ArrayList<>();
            for (EntityGroup group : EntityGroup.values()) {
                groups.add(group(group, counts.getOrDefault(group, 0)));
            }
            GuiRows.place(view, viewer, 1, 0, GuiGlass.ORANGE, text("performance.gui.entities.row.clear"), groups);
        }
    }

    private GuiButton group(EntityGroup group, int count) {
        String key = "performance.gui.entities.group." + group.id();
        List<Component> lore = new ArrayList<>(wrapped(key + ".lore"));
        lore.addAll(wrapped(key + ".stays"));
        GuiButton button = GuiButton.of(GuiItem.of(icon(group), text(key + ".name", count), lore), click -> ask(click.viewer(), group));
        return count > 0 ? button : button.unavailable(text("performance.gui.entities.nothing-to-clear"));
    }

    /** Counted again: the page may have been open for a while. */
    private void ask(Player viewer, EntityGroup group) {
        ClearPreview preview = ctx.samplingService().previewClear(group.types(), null);
        int count = preview.count();
        String key = "performance.gui.entities.group." + group.id();
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text(key + ".ask", count));
        question.line(text(key + ".lore")).line(text(key + ".stays"));
        PerformanceGuiActions.warnOfLasting(question, preview, messages);
        question.line(text("performance.gui.entities.forever"))
                .danger(ConfirmationDialog.DangerLevel.DANGEROUS).icon(icon(group))
                .confirmLabel(text("performance.gui.entities.clear-confirm", count))
                .open(viewer, framework, messages, confirmed -> PerformanceGuiActions.<ClearEntitiesInput>runAction(ctx, viewer, ClearEntitiesAction.ID,
                        new ClearEntitiesInput(group.types(), null), () -> this.open(viewer)));
    }

    private static Material icon(EntityGroup group) {
        return switch (group) {
            case ITEMS -> Material.APPLE;
            case MONSTERS -> Material.ZOMBIE_HEAD;
            case ANIMALS -> Material.WHEAT;
            case MINECARTS -> Material.MINECART;
            case ALL -> Material.LAVA_BUCKET;
        };
    }
}
