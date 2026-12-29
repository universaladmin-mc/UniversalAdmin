package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.modules.moderation.FreezeRuntimeState;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentType;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Revokes every currently-active FREEZE for the target, or the one with the given number - independent action against the repository, not a {@code ReversibleAction} undo (see {@link UnbanAction}). */
public final class UnfreezeAction implements Action<UnfreezeInput, List<Punishment>> {

    public static final ActionId ID = ModerationActionIds.UNFREEZE;

    private final FreezeRuntimeState freezeState;
    private final Lifting lifting;

    public UnfreezeAction(FreezeRuntimeState freezeState, Lifting lifting) {
        this.freezeState = freezeState;
        this.lifting = lifting;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<List<Punishment>>> execute(ActionContext context, UnfreezeInput input) {
        return lifting.lift(context, ID, Set.of(PunishmentType.FREEZE), input.targetId(), input.number(),
                "moderation.result.unfreeze", "moderation.action.not-frozen").thenApply(result -> {
                    if (result instanceof ActionResult.Success<List<Punishment>> lifted && !ModerationResults.othersInForce(lifted)) {
                        freezeState.setFrozen(input.targetId(), false);
                    }
                    return result;
                });
    }
}
