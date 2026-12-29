package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Lifting a punishment undoes what its issuer decided, so the guards are
 * asked about them, too: a moderator does not lift the ban of an admin. Who
 * issued it is only known after reading it, so the actions that lift
 * something ask here and not before they start.
 */
public final class Lifting {

    private final PunishmentService punishments;
    private final ActionExecutor executor;

    public Lifting(PunishmentService punishments, ActionExecutor executor) {
        this.punishments = punishments;
        this.executor = executor;
    }

    /**
     * Runs {@code lift}, unless a guard objects because of who issued one of
     * the punishments {@code inForce} reads.
     */
    <R> CompletableFuture<ActionResult<R>> unlessRefused(ActionContext context, ActionId action,
            Function<PunishmentService, CompletableFuture<? extends Collection<Punishment>>> inForce,
            Supplier<CompletableFuture<ActionResult<R>>> lift) {
        return inForce.apply(punishments).thenCompose(found -> {
            for (Punishment punishment : found) {
                Optional<ActionResult.Failure<R>> objection = objection(context, action, punishment);
                if (objection.isPresent()) {
                    return CompletableFuture.completedFuture(objection.get());
                }
            }
            return lift.get();
        });
    }

    /** The console, imports and Discord issue punishments without a player id - nobody to outrank. */
    private <R> Optional<ActionResult.Failure<R>> objection(ActionContext context, ActionId action, Punishment punishment) {
        UUID issuer = punishment.actorId();
        return issuer == null ? Optional.empty()
                : executor.undoObjection(context, action, ActionTarget.player(issuer, punishment.actorName()));
    }
}
