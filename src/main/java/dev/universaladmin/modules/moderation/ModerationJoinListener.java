package dev.universaladmin.modules.moderation;

import com.google.common.net.InetAddresses;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.login.NoAnswerException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Optional;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Denies login for an actively banned target - pure event-to-service-call
 * translation, no business logic here (see docs/development/architecture-rules.md's "no
 * Bukkit event listeners with logic" rule; the actual "is this player banned"
 * decision lives in {@link PunishmentService}). {@link AsyncPlayerPreLoginEvent}
 * fires off the main thread (before a {@code Player} object even exists),
 * which is exactly what a DB-backed ban lookup needs - waiting for the
 * answer here is the standard idiom for this event, not a main-thread stall.
 * {@link LoginGuard} bounds the wait and knows what happens without an
 * answer. In network mode the database is shared, so a ban from any server
 * applies here as well.
 */
public final class ModerationJoinListener implements Listener {

    private final PunishmentService punishmentService;
    private final FreezeRuntimeState freezeRuntimeState;
    private final PunishmentEnforcer enforcer;
    private final ModerationPlayerStatus status;
    private final LoginGuard guard;

    public ModerationJoinListener(PunishmentService punishmentService, FreezeRuntimeState freezeRuntimeState, PunishmentEnforcer enforcer,
            ModerationPlayerStatus status, LoginGuard guard) {
        this.punishmentService = punishmentService;
        this.freezeRuntimeState = freezeRuntimeState;
        this.enforcer = enforcer;
        this.status = status;
        this.guard = guard;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        try {
            check(event);
        } catch (NoAnswerException e) {
            guard.unchecked(event, "bans", e);
        }
    }

    private void check(AsyncPlayerPreLoginEvent event) throws NoAnswerException {
        Optional<Punishment> ban = guard.await(punishmentService.activeBan(event.getUniqueId()));
        if (ban.isEmpty() && event.getAddress() != null) {
            ban = ipBan(event.getAddress());
        }
        if (ban.isPresent()) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, enforcer.banScreen(ban.get()));
            return;
        }
        // Populates FreezeRuntimeState here (async-safe context) so
        // FreezeGuardListener's hot-path checks never need to query the
        // database themselves - see that class's javadoc. Also how a freeze
        // follows a player who switches servers in network mode.
        freezeRuntimeState.login(event.getUniqueId(), guard.await(punishmentService.activeFreeze(event.getUniqueId()))
                .map(freeze -> new FreezeRuntimeState.Freeze(freeze.actorName(), freeze.createdAt()))
                .orElse(null));
        // The mutes for the same reason: chat, signs and commands are checked against memory.
        status.login(event.getUniqueId(), guard.await(punishmentService.activeMutes(event.getUniqueId())));
    }

    /** An IPv6 address also in its short form ({@code 2001:db8::1}) - bans imported before 2.0 kept the way the other plugin wrote it. */
    private Optional<Punishment> ipBan(InetAddress address) throws NoAnswerException {
        Optional<Punishment> ban = guard.await(punishmentService.activeIpBan(address.getHostAddress()));
        return ban.isEmpty() && address instanceof Inet6Address
                ? guard.await(punishmentService.activeIpBan(InetAddresses.toAddrString(address)))
                : ban;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        freezeRuntimeState.joined(event.getPlayer().getUniqueId());
    }
}
