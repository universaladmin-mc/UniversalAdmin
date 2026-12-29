package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** "Watch unseen" on a profile: vanish, then go there - in this order, or the player sees them arrive. */
public final class WatchUnseenEntry implements PlayerMenuEntry {

    private final ModerationGuiContext ctx;

    public WatchUnseenEntry(ModerationGuiContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public String id() {
        return "core:moderation.watch";
    }

    @Override
    public PlayerMenuGroup group() {
        return PlayerMenuGroup.HELP;
    }

    @Override
    public int order() {
        return 4;
    }

    @Override
    public PermissionNode permission() {
        return ModerationPermissions.VANISH;
    }

    @Override
    public boolean visible(Player viewer, PlayerRef target) {
        return viewer.hasPermission(PlayerTools.TELEPORT.value()) && !viewer.getUniqueId().equals(target.id())
                && ctx.services().get(PlayerTools.class).isPresent();
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        return GuiItem.of(Material.ENDER_EYE, ctx.text("moderation.gui.watch"), List.of(ctx.text(
                ctx.vanishService().isVanished(viewer.getUniqueId()) ? "moderation.gui.watch-vanished" : "moderation.gui.watch-lore")));
    }

    @Override
    public GuiButton button(Player viewer, PlayerRef target) {
        GuiButton button = PlayerMenuEntry.super.button(viewer, target);
        return ctx.onlineHere(viewer, target.id()) ? button : button.unavailable(ctx.text("moderation.gui.moderate.not-here"));
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        Player viewer = context.viewer();
        PlayerTools tools = ctx.services().get(PlayerTools.class).orElse(null);
        if (tools == null) {
            return;
        }
        if (ctx.vanishService().isVanished(viewer.getUniqueId())) {
            context.close();
            tools.goTo(viewer, target);
            return;
        }
        GuiActions.run(ctx.actionExecutor(), ctx.scheduler(), ctx.messages(), viewer, ModerationActionIds.VANISH, null, done -> {
            // Only if it worked: a teleport in full sight is what this button is there to avoid.
            if (ctx.vanishService().isVanished(viewer.getUniqueId())) {
                viewer.sendMessage(ctx.text("moderation.result.vanish-on"));
                viewer.closeInventory();
                tools.goTo(viewer, target);
            }
        });
    }
}
