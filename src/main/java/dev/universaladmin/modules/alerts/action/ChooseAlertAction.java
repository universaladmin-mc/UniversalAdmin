package dev.universaladmin.modules.alerts.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.alerts.AlertChoiceStore;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.StaffAlerts;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Somebody switches a kind of alert on or off, for nobody but themselves. */
public final class ChooseAlertAction implements Action<ChooseAlertAction.Input, Void> {

    public static final ActionId ID = ActionId.core("alerts.choose");

    /** @param kind the {@linkplain AlertKind#id id} */
    public record Input(String kind, boolean wanted) {
    }

    private final StaffAlerts alerts;
    private final AlertChoiceStore choices;

    public ChooseAlertAction(StaffAlerts alerts, AlertChoiceStore choices) {
        this.alerts = alerts;
        this.choices = choices;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, Input input) {
        if (context.actor().playerId() == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only")));
        }
        Optional<AlertKind> kind = alerts.kinds().stream().filter(known -> known.id().toString().equals(input.kind()))
                .filter(known -> context.actor().hasPermission(known.permission())).findFirst();
        if (kind.isEmpty()) {
            return CompletableFuture.completedFuture(
                    ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("alerts.unknown"), input.kind()));
        }
        return choices.choose(context.actor().playerId(), kind.get().id(), input.wanted()).handle((done, error) -> error != null
                ? ActionResult.internalError(error)
                : ActionResult.success(null, MessageKey.of(input.wanted() ? "alerts.switched-on" : "alerts.switched-off"), kind.get().name()));
    }
}
