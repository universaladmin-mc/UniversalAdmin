package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentEnforcer;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;

/**
 * Kicks a player and records the kick for history - see {@link Punishment#kick}.
 * The player must be online: here, or (network mode) on another server, which
 * then does the kick itself when it hears about it ({@code NetworkModerationBridge}).
 */
public final class KickAction implements Action<KickInput, Punishment> {

    public static final ActionId ID = ModerationActionIds.KICK;

    private final TaskScheduler scheduler;
    private final PunishmentService punishmentService;
    private final PunishmentEnforcer enforcer;
    private final NetworkService network;

    public KickAction(
            TaskScheduler scheduler, PunishmentService punishmentService, PunishmentEnforcer enforcer,
            NetworkService network) {
        this.scheduler = scheduler;
        this.punishmentService = punishmentService;
        this.enforcer = enforcer;
        this.network = network;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Punishment>> execute(ActionContext context, KickInput input) {
        boolean hidden = context.hides(input.targetId());
        return scheduler.supplyOnMainThread(() -> Optional.ofNullable(Bukkit.getPlayer(input.targetId())).map(PlayerNames::real))
                .thenCompose(here -> here.isPresent() && !hidden ? CompletableFuture.completedFuture(here) : nameElsewhere(input.targetId()))
                .thenApply(name -> name.filter(found -> !hidden))
                .thenCompose(name -> name.isPresent() ? kick(context, input, name.get()) : CompletableFuture.completedFuture(
                        ActionResult.<Punishment>failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of("moderation.action.offline"))))
                .exceptionally(ActionResult::internalError);
    }

    /** Not from the list of players, which is some seconds old: nobody is kicked who has left, and whoever just changed servers is. */
    private CompletableFuture<Optional<String>> nameElsewhere(UUID targetId) {
        return network.locate(targetId).thenApply(found -> found.map(player -> PlayerNames.real(targetId, player.name())));
    }

    private CompletableFuture<ActionResult<Punishment>> kick(ActionContext context, KickInput input, String targetName) {
        return punishmentService.recordKick(
                        input.targetId(), targetName, context.actor().playerId(), context.actor().displayName(), input.reason(),
                        input.template())
                .thenApply(punishment -> {
                    scheduler.runOnMainThread(() -> enforcer.enforce(punishment));
                    return ModerationResults.issued(context, punishment);
                });
    }
}
