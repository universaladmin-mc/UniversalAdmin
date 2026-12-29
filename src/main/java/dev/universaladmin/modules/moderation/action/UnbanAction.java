package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Revokes every currently-active BAN/TEMP_BAN/IP_BAN for the target - not a {@link dev.universaladmin.action.ReversibleAction} undo of BAN, an independent action against the repository (no undo-history stack exists, see docs/architecture/actions.md). */
public final class UnbanAction implements Action<UnbanInput, List<Punishment>> {

    public static final ActionId ID = ModerationActionIds.UNBAN;

    private final PunishmentService punishmentService;
    private final Lifting lifting;

    public UnbanAction(PunishmentService punishmentService, Lifting lifting) {
        this.punishmentService = punishmentService;
        this.lifting = lifting;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<List<Punishment>>> execute(ActionContext context, UnbanInput input) {
        return lifting.unlessRefused(context, ID, punishments -> punishments.inForce(input.targetId(), PunishmentService.BANS),
                () -> punishmentService.unban(input.targetId(), context.actor().displayName()).thenApply(revoked -> revoked.isEmpty()
                        ? ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of("moderation.action.not-banned"))
                        : ModerationResults.lifted(revoked, "moderation.result.unban")));
    }
}
