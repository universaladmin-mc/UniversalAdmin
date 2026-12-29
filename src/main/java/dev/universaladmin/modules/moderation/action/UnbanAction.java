package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Revokes every currently-active BAN/TEMP_BAN/IP_BAN for the target, or the one with the given number - not a {@link dev.universaladmin.action.ReversibleAction} undo of BAN, an independent action against the repository (no undo-history stack exists, see docs/architecture/actions.md). */
public final class UnbanAction implements Action<UnbanInput, List<Punishment>> {

    public static final ActionId ID = ModerationActionIds.UNBAN;

    private final Lifting lifting;

    public UnbanAction(Lifting lifting) {
        this.lifting = lifting;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<List<Punishment>>> execute(ActionContext context, UnbanInput input) {
        return lifting.lift(context, ID, PunishmentService.BANS, input.targetId(), input.number(),
                "moderation.result.unban", "moderation.action.not-banned");
    }
}
