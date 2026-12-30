package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
     * Lifts what is in force for a player.
     *
     * @param types   what may be lifted
     * @param number  the only punishment to lift, {@code 0} for all of {@code types}
     * @param done    the message about it, see {@link ModerationResults#lifted}
     * @param nothing the message if none of {@code types} is in force
     */
    CompletableFuture<ActionResult<List<Punishment>>> lift(ActionContext context, ActionId action, Set<PunishmentType> types,
            UUID targetId, long number, String done, String nothing) {
        if (number != 0) {
            return liftOne(context, action, types, targetId, number, done);
        }
        return unlessRefused(context, action, all -> all.inForce(targetId, types),
                () -> punishments.lift(targetId, types, context.actor().displayName()).thenApply(lifted -> lifted.isEmpty()
                        ? ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of(nothing))
                        : ModerationResults.lifted(context, lifted, done)));
    }

    private CompletableFuture<ActionResult<List<Punishment>>> liftOne(ActionContext context, ActionId action, Set<PunishmentType> types,
            UUID targetId, long number, String done) {
        return punishments.findById(number).thenCompose(found -> {
            Optional<Punishment> inForce = found.filter(one -> one.targetId().equals(targetId) && types.contains(one.type())
                    && one.isActiveAt(Instant.now()));
            if (inForce.isEmpty()) {
                return CompletableFuture.completedFuture(notInForce(number));
            }
            Optional<ActionResult.Failure<List<Punishment>>> objection = objection(context, action, inForce.get());
            if (objection.isPresent()) {
                return CompletableFuture.completedFuture(objection.get());
            }
            return punishments.liftOne(number, context.actor().displayName()).thenCompose(lifted -> lifted.isEmpty()
                    ? CompletableFuture.completedFuture(notInForce(number))
                    : punishments.stillInForce(lifted.get(), types)
                            .thenApply(others -> ModerationResults.liftedOne(context, lifted.get(), others, done)));
        });
    }

    private static ActionResult<List<Punishment>> notInForce(long number) {
        return ActionResult.failure(ActionResult.FailureReason.NOT_FOUND,
                MessageKey.of("moderation.punishment.nothing-to-lift"), Long.toString(number));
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
