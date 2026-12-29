package dev.universaladmin.modules.worlds.gui;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.modules.worlds.WorldBorderSnapshot;
import dev.universaladmin.modules.worlds.WorldFormat;
import dev.universaladmin.modules.worlds.WorldsPermissions;
import dev.universaladmin.modules.worlds.action.SetWorldBorderCenterInput;
import dev.universaladmin.modules.worlds.action.SetWorldBorderDamageInput;
import dev.universaladmin.modules.worlds.action.SetWorldBorderSizeInput;
import dev.universaladmin.modules.worlds.action.SetWorldBorderWarningInput;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Ephemeral World Border management page - center/size/damage/warning,
 * covering everything {@link org.bukkit.WorldBorder} exposes ("soweit API").
 */
public final class WorldBorderPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("worlds.border");

    /** The slider's end - longer transitions are a command away ({@code /admin world border}). */
    private static final float MAX_TRANSITION_SECONDS = 600;

    private final WorldsGuiContext ctx;
    private final String worldName;

    public WorldBorderPage(WorldsGuiContext ctx, String worldName) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.worldName = worldName;
    }

    @Override
    protected Component title(Player viewer) {
        return text("worlds.gui.border.title", worldName);
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(framework.icons().empty(), text("worlds.gui.not-found")));
            return;
        }
        WorldBorderSnapshot border = ctx.infoService().border(world);

        int slot = GuiLayout.CONTENT_START_SLOT;
        view.place(slot++, field("worlds.gui.border.center", WorldsGuiFormat.coordinates(border.center())));
        view.place(slot++, field("worlds.gui.border.size", WorldFormat.number(border.size())));
        view.place(slot++, field("worlds.gui.border.damage-amount", WorldFormat.number(border.damageAmount())));
        view.place(slot++, field("worlds.gui.border.damage-buffer", WorldFormat.number(border.damageBuffer())));
        view.place(slot++, field("worlds.gui.border.warning-distance", String.valueOf(border.warningDistance())));
        view.place(slot++, field("worlds.gui.border.warning-time", String.valueOf(border.warningTime())));

        int actionSlot = GuiLayout.CONTENT_START_SLOT + GuiLayout.COLUMNS;
        view.place(actionSlot++, new GuiButton(GuiItem.of(Material.COMPASS, text("worlds.gui.border.set-center")),
                WorldsPermissions.BORDER, clickCtx -> promptCenter(clickCtx.viewer(), border)), viewer);
        view.place(actionSlot++, new GuiButton(GuiItem.of(Material.MAP, text("worlds.gui.border.set-size")),
                WorldsPermissions.BORDER, clickCtx -> promptSize(clickCtx.viewer(), border)), viewer);
        view.place(actionSlot++, new GuiButton(GuiItem.of(Material.MAGMA_BLOCK, text("worlds.gui.border.set-damage")),
                WorldsPermissions.BORDER, clickCtx -> promptDamage(clickCtx.viewer(), border)), viewer);
        view.place(actionSlot, new GuiButton(GuiItem.of(Material.BELL, text("worlds.gui.border.set-warning")),
                WorldsPermissions.BORDER, clickCtx -> promptWarning(clickCtx.viewer(), border)), viewer);
    }

    /** Center as two fields, or the viewer's own position (ADR 0023). */
    private void promptCenter(Player viewer, WorldBorderSnapshot border) {
        GuiForm.builder(text("worlds.gui.border.set-center"))
                .text("x", text("worlds.gui.prompt.border-x"), WorldFormat.number(border.center().getX()), 16)
                .text("z", text("worlds.gui.prompt.border-z"), WorldFormat.number(border.center().getZ()), 16)
                .toggle("here", text("worlds.gui.prompt.border-here"), false)
                .open(viewer, text("gui.confirm"), text("gui.cancel"), response -> {
                    boolean here = response.toggle("here");
                    if (here && !viewer.getWorld().getName().equals(worldName)) {
                        viewer.sendMessage(text("worlds.action.other-world", worldName));
                        this.open(viewer);
                        return;
                    }
                    Double x = decimal(viewer, here ? WorldFormat.number(viewer.getLocation().getX()) : response.text("x"));
                    if (x == null) {
                        return;
                    }
                    Double z = decimal(viewer, here ? WorldFormat.number(viewer.getLocation().getZ()) : response.text("z"));
                    if (z == null) {
                        return;
                    }
                    WorldsGuiActions.runAction(ctx, viewer, WorldActionIds.SET_BORDER_CENTER,
                            new SetWorldBorderCenterInput(worldName, x, z), () -> this.open(viewer));
                }, () -> this.open(viewer));
    }

    /** Size as a field (it reaches millions of blocks), the transition time as a slider. */
    private void promptSize(Player viewer, WorldBorderSnapshot border) {
        GuiForm.builder(text("worlds.gui.border.set-size"))
                .text("size", text("worlds.gui.prompt.border-size-value"), WorldFormat.number(border.size()), 16)
                .number("transition", text("worlds.gui.prompt.border-transition"), 0, MAX_TRANSITION_SECONDS, 5, 0)
                .open(viewer, text("gui.confirm"), text("gui.cancel"), response -> {
                    Double size = decimal(viewer, response.text("size"));
                    if (size == null) {
                        return;
                    }
                    long transition = Math.round(response.number("transition"));
                    WorldsGuiActions.runAction(ctx, viewer, WorldActionIds.SET_BORDER_SIZE,
                            new SetWorldBorderSizeInput(worldName, size, transition == 0 ? null : transition), () -> this.open(viewer));
                }, () -> this.open(viewer));
    }

    private void promptDamage(Player viewer, WorldBorderSnapshot border) {
        GuiForm.builder(text("worlds.gui.border.set-damage"))
                .text("amount", text("worlds.gui.prompt.border-damage-amount"), WorldFormat.number(border.damageAmount()), 16)
                .text("buffer", text("worlds.gui.prompt.border-damage-buffer"), WorldFormat.number(border.damageBuffer()), 16)
                .open(viewer, text("gui.confirm"), text("gui.cancel"), response -> {
                    Double amount = decimal(viewer, response.text("amount"));
                    Double buffer = amount == null ? null : decimal(viewer, response.text("buffer"));
                    if (buffer == null) {
                        return;
                    }
                    WorldsGuiActions.runAction(ctx, viewer, WorldActionIds.SET_BORDER_DAMAGE,
                            new SetWorldBorderDamageInput(worldName, amount, buffer), () -> this.open(viewer));
                }, () -> this.open(viewer));
    }

    private void promptWarning(Player viewer, WorldBorderSnapshot border) {
        GuiForm.builder(text("worlds.gui.border.set-warning"))
                .text("distance", text("worlds.gui.prompt.border-warning-distance"), String.valueOf(border.warningDistance()), 10)
                .text("time", text("worlds.gui.prompt.border-warning-time"), String.valueOf(border.warningTime()), 10)
                .open(viewer, text("gui.confirm"), text("gui.cancel"), response -> {
                    Integer distance = whole(viewer, response.text("distance"));
                    Integer time = distance == null ? null : whole(viewer, response.text("time"));
                    if (time == null) {
                        return;
                    }
                    WorldsGuiActions.runAction(ctx, viewer, WorldActionIds.SET_BORDER_WARNING,
                            new SetWorldBorderWarningInput(worldName, distance, time), () -> this.open(viewer));
                }, () -> this.open(viewer));
    }

    /** The number typed into a field - with a comma or a point; otherwise says so and shows the page again. */
    private Double decimal(Player viewer, String typed) {
        OptionalDouble value = Arguments.decimal(typed);
        if (value.isEmpty()) {
            invalid(viewer, typed);
            return null;
        }
        return value.getAsDouble();
    }

    private Integer whole(Player viewer, String typed) {
        OptionalInt value = Arguments.integer(typed);
        if (value.isEmpty()) {
            invalid(viewer, typed);
            return null;
        }
        return value.getAsInt();
    }

    private void invalid(Player viewer, String typed) {
        viewer.sendMessage(text("command.error.invalid-number", typed));
        this.open(viewer);
    }

    private GuiItem field(String labelKey, String value) {
        return GuiItem.of(Material.PAPER, text(labelKey), List.of(Component.text(value, NamedTextColor.GRAY)));
    }
}
