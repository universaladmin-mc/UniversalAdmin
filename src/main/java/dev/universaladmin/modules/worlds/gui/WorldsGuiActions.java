package dev.universaladmin.modules.worlds.gui;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import org.bukkit.entity.Player;

/**
 * Shared glue for every Worlds GUI page that calls into {@link
 * dev.universaladmin.action.ActionExecutor} - identical shape to {@code
 * ServerGuiActions}/{@code ModerationGuiActions}.
 */
final class WorldsGuiActions {

    private WorldsGuiActions() {
    }

    static ActionContext contextFor(Player viewer) {
        Actor actor = Actor.player(viewer.getUniqueId(), PlayerNames.real(viewer), new PermissiblePermissionEvaluator(viewer));
        return new ActionContext(actor, Source.GUI);
    }

    static <I> void runAction(WorldsGuiContext ctx, Player viewer, ActionId id, I input, Runnable onDone) {
        Runnable next = GuiActions.ifStillThere(viewer, onDone);
        ctx.actionExecutor().<I, Object>execute(id, contextFor(viewer), input)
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

    /** Tells {@code viewer} what the action did (or why it failed) - see {@link GuiActions#report}. */
    static void notifyResult(Player viewer, MessageService messages, ActionResult<?> result) {
        GuiActions.report(viewer, messages, result, MessageKey.of("worlds.gui.action.success"));
    }

    static void notifyError(Player viewer, MessageService messages) {
        viewer.sendMessage(ComponentMessages.render(messages.get(viewer, MessageKey.of("worlds.gui.action.error"))));
    }
}
