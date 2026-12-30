package dev.universaladmin.modules.moderation.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentEnforcer;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.alts.AltService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Bans the target's current IP address - requires them to be online to
 * capture it (same {@code Player#getAddress()} idiom {@code
 * GetPlayerIpAddressAction} uses), since there is no other reliable source
 * for a player's IP in this codebase. Always kicks the target: an IP ban
 * that doesn't also end the current session would be surprising.
 *
 * <p>It locks out everybody at that address, so the guards are asked about
 * each of them, not only about the player it names: who else plays from there
 * right now, and - with alt detection on - who did lately.
 */
public final class IpBanAction implements Action<IpBanInput, Punishment> {

    public static final ActionId ID = ModerationActionIds.IP_BAN;

    private final TaskScheduler scheduler;
    private final PunishmentService punishmentService;
    private final PunishmentEnforcer enforcer;
    private final NetworkService network;
    private final ActionExecutor executor;
    private final AltService alts;

    public IpBanAction(
            TaskScheduler scheduler, PunishmentService punishmentService, PunishmentEnforcer enforcer,
            NetworkService network, ActionExecutor executor, AltService alts) {
        this.scheduler = scheduler;
        this.punishmentService = punishmentService;
        this.enforcer = enforcer;
        this.network = network;
        this.executor = executor;
        this.alts = alts;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Punishment>> execute(ActionContext context, IpBanInput input) {
        CompletableFuture<ActionResult<Punishment>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            boolean hidden = context.hides(input.targetId());
            Player target = hidden ? null : Bukkit.getPlayer(input.targetId());
            InetSocketAddress address = target != null ? target.getAddress() : null;
            if (target == null || address == null || address.getAddress() == null) {
                // The address is only known while the player is connected
                // here - on another server of the network, say where.
                network.locate(input.targetId()).whenComplete((elsewhere, error) -> future.complete(error != null
                        ? ActionResult.internalError(error)
                        : elsewhere.filter(found -> !hidden).<ActionResult<Punishment>>map(player -> ActionResult.failure(ActionResult.FailureReason.CONFLICT,
                                        MessageKey.of("moderation.action.ipban-other-server"), player.name(), player.server()))
                                .orElseGet(() -> ActionResult.failure(ActionResult.FailureReason.NOT_FOUND,
                                        MessageKey.of("moderation.action.no-ip-address")))));
                return;
            }
            String ip = address.getAddress().getHostAddress();
            String targetName = PlayerNames.real(target);

            if (Bukkit.getOnlinePlayers().stream().filter(player -> ip.equals(PunishmentEnforcer.addressOf(player)))
                    .anyMatch(player -> refused(context, player.getUniqueId(), player.getName()))) {
                future.complete(sharedAddress());
                return;
            }
            alts.accountsAt(address.getAddress())
                    .thenCompose(accounts -> accounts.stream().anyMatch(account -> refused(context, account.playerId(), account.name()))
                            ? CompletableFuture.completedFuture(IpBanAction.<Punishment>sharedAddress())
                            : issue(context, input, targetName, ip))
                    .whenComplete((result, error) -> future.complete(error == null ? result : ActionResult.internalError(error)));
        });
        return future;
    }

    private CompletableFuture<ActionResult<Punishment>> issue(ActionContext context, IpBanInput input, String targetName, String ip) {
        return punishmentService.issue(PunishmentType.IP_BAN, input.targetId(), targetName, ip,
                        context.actor().playerId(), context.actor().displayName(), input.reason(), input.expiresAt())
                .thenApply(punishment -> {
                    scheduler.runOnMainThread(() -> enforcer.enforce(punishment));
                    return ModerationResults.issued(context, punishment);
                });
    }

    private boolean refused(ActionContext context, UUID playerId, String name) {
        return executor.objection(context, ID, ActionTarget.player(playerId, name)).isPresent();
    }

    /** Without a name: who plays from whose address is not for everybody who may ban. */
    private static <R> ActionResult<R> sharedAddress() {
        return ActionResult.failure(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("moderation.action.ipban-shared-address"));
    }
}
