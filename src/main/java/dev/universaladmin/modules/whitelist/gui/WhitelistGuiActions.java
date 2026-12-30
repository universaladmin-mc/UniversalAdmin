package dev.universaladmin.modules.whitelist.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.whitelist.WhitelistMemberView;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Shared glue for every Whitelist GUI page that calls into {@link dev.universaladmin.action.ActionExecutor} - identical shape to {@code ServerGuiActions}. */
final class WhitelistGuiActions {

    private WhitelistGuiActions() {
    }

    static <I> void runAction(WhitelistGuiContext ctx, Player viewer, ActionId id, I input, Runnable onDone) {
        runAction(ctx, viewer, null, id, input, onDone);
    }

    /** @param about the player it is done to by the name {@code viewer} reads, {@code null} if it is about nobody in particular */
    static <I> void runAction(WhitelistGuiContext ctx, Player viewer, PlayerRef about, ActionId id, I input, Runnable onDone) {
        Runnable next = GuiActions.ifStillThere(viewer, onDone);
        ctx.actionExecutor().<I, Object>execute(id, GuiActions.contextFor(viewer, about), input)
                .whenComplete((result, error) -> ctx.scheduler().runOnMainThread(() -> {
                    if (!viewer.isOnline()) {
                        return;
                    }
                    if (error != null) {
                        notifyError(viewer, ctx.messages());
                    } else {
                        notifyResult(viewer, ctx.messages(), result);
                    }
                    next.run();
                }));
    }

    /** Whether {@code member} is online as far as {@code viewer} may know: the list names accounts, not nicks. */
    static boolean online(Player viewer, WhitelistMemberView member) {
        Player here = Bukkit.getPlayer(member.playerId());
        return member.online() && (here == null || viewer.canSee(here))
                && !PlayerNames.isBehindNick(viewer, new PlayerRef(member.playerId(), member.playerName()));
    }

    /** Tells {@code viewer} what the action did (or why it failed) - see {@link GuiActions#report}. */
    static void notifyResult(Player viewer, MessageService messages, ActionResult<?> result) {
        GuiActions.report(viewer, messages, result, MessageKey.of("whitelist.gui.action.success"));
    }

    static void notifyError(Player viewer, MessageService messages) {
        viewer.sendMessage(ComponentMessages.render(messages.get(viewer, MessageKey.of("whitelist.gui.action.error"))));
    }
}
