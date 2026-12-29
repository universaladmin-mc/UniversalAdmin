package dev.universaladmin.modules.performance.gui;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.performance.PerformanceSamplingService.ClearPreview;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import org.bukkit.entity.Player;

/** Shared glue for every Performance GUI page that calls into {@link dev.universaladmin.action.ActionExecutor} - identical shape to {@code ServerGuiActions}. */
final class PerformanceGuiActions {

    private PerformanceGuiActions() {
    }

    static ActionContext contextFor(Player viewer) {
        Actor actor = Actor.player(viewer.getUniqueId(), PlayerNames.real(viewer), new PermissiblePermissionEvaluator(viewer));
        return new ActionContext(actor, Source.GUI);
    }

    static <I> void runAction(PerformanceGuiContext ctx, Player viewer, ActionId id, I input, Runnable onDone) {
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

    /** Of the monsters about to go, those somebody may miss: the others would have despawned anyway. */
    static void warnOfLasting(ConfirmationDialog.Builder question, ClearPreview preview, MessageService messages) {
        if (preview.lasting() > 0) {
            question.line(ComponentMessages.render(messages.get(MessageKey.of("performance.gui.entities.clear-lasting"), preview.lasting())));
        }
    }

    /** Tells {@code viewer} what the action did (or why it failed) - see {@link GuiActions#report}. */
    static void notifyResult(Player viewer, MessageService messages, ActionResult<?> result) {
        GuiActions.report(viewer, messages, result, MessageKey.of("performance.gui.action.success"));
    }

    static void notifyError(Player viewer, MessageService messages) {
        viewer.sendMessage(ComponentMessages.render(messages.get(viewer, MessageKey.of("performance.gui.action.error"))));
    }
}
