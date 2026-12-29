package dev.universaladmin.modules.players.gui;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.modules.players.PlayerPermissions;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.inventory.LiveInventoryKind;
import dev.universaladmin.modules.players.inventory.LiveInventorySlot;
import dev.universaladmin.player.Whereabouts;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * A player's ender chest, live in both directions - same mechanism as
 * {@link PlayerInventoryPage}, gated on {@code players.enderchest.*}.
 */
public final class PlayerEnderChestPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("players.enderchest");

    private final PlayerGuiContext ctx;
    private final UUID targetId;
    private final String targetName;

    public PlayerEnderChestPage(PlayerGuiContext ctx, UUID targetId, String targetName) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.targetId = targetId;
        this.targetName = targetName;
    }

    /** The player by the name this page was opened with. */
    private PlayerRef asked() {
        return new PlayerRef(targetId, targetName);
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PlayerPermissions.ENDERCHEST_VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text(mayEdit(viewer) && objection(viewer).isEmpty()
                ? "players.gui.enderchest.title" : "players.gui.enderchest.title-view-only", targetName);
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        Player target = Whereabouts.here(viewer, asked()).orElse(null);
        if (target == null) {
            view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2), GuiItem.of(framework.icons().empty(), text("players.action.offline")));
            return;
        }

        Optional<ActionResult.Failure<Object>> objection = mayEdit(viewer) ? objection(viewer) : Optional.empty();
        boolean canEdit = mayEdit(viewer) && objection.isEmpty();
        view.editable(canEdit);
        view.place(LiveInventoryLayout.LEGEND_SLOT, GuiButton.of(GuiItem.of(Material.ENDER_EYE, text("players.gui.enderchest.legend"),
                List.of(objection.map(failure -> ComponentMessages.render(GuiActions.failureText(messages, failure)))
                                .orElseGet(() -> text(canEdit
                                        ? "players.gui.inventory.legend-live-edit" : "players.gui.inventory.legend-live-view")))),
                clickCtx -> { }), viewer);

        List<LiveInventorySlot> slots = LiveInventoryLayout.enderChest();
        LiveInventoryLayout.lockFreeSlots(view, viewer, slots);
        ctx.liveInventory().start(view, viewer, target, LiveInventoryKind.ENDER_CHEST, canEdit, slots);
    }

    private static boolean mayEdit(Player viewer) {
        return viewer.hasPermission(PlayerPermissions.ENDERCHEST_EDIT.value());
    }

    /** Why it stays view-only although the viewer has the permission - the legend says so. */
    private Optional<ActionResult.Failure<Object>> objection(Player viewer) {
        return ctx.editObjection(viewer, PlayerActionIds.ENDERCHEST_EDIT, ActionTarget.player(targetId, targetName));
    }
}
