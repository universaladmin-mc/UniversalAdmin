package dev.universaladmin.modules.moderation;

import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.login.NoAnswerException;
import dev.universaladmin.network.NetworkService;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Reconnect-restore plus "show currently-vanished players to a newly-joined
 * bypass-permission viewer" - pure event-to-service-call translation (see
 * {@link ModerationJoinListener}'s javadoc for the same rule).
 *
 * <p>The persisted-vanish DB check happens in {@link #onPreLogin} (async,
 * before a {@code Player} object even exists - the standard idiom, same as
 * the ban check) so {@link #onJoin} (synchronous, on the main thread) only
 * ever does an in-memory {@link VanishRuntimeState} read, never blocks on IO.
 *
 * <p>In network mode a vanished player switching servers stays vanished even
 * with {@code vanish.restore-on-reconnect} off: a server switch is not a
 * reconnect. They count as switching while the network still lists them on
 * another server - the proxy connects them here before the old server sees
 * them leave.
 */
public final class VanishReconnectListener implements Listener {

    private final VanishService vanishService;
    private final VanishRuntimeState runtimeState;
    private final NetworkService network;
    private final LoginGuard guard;
    /**
     * Vanished players between login and join. Not the runtime state yet: who
     * logs in a second time is thrown out of the first session in between,
     * and that quit clears it.
     */
    private final Set<UUID> joining = ConcurrentHashMap.newKeySet();

    public VanishReconnectListener(VanishService vanishService, VanishRuntimeState runtimeState, NetworkService network, LoginGuard guard) {
        this.vanishService = vanishService;
        this.runtimeState = runtimeState;
        this.network = network;
        this.guard = guard;
    }

    /** After the checks that may refuse the login - for who does not get in there is nothing to load. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        joining.remove(event.getUniqueId());
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED
                || !(vanishService.restoreOnReconnectEnabled() || switchingServers(event.getUniqueId()))) {
            return;
        }
        try {
            if (guard.await(vanishService.hasPersistedVanish(event.getUniqueId()))) {
                joining.add(event.getUniqueId());
            }
        } catch (NoAnswerException e) {
            guard.incomplete(event, "Could not check whether " + event.getName() + " is vanished - they join visibly", e);
        }
    }

    /**
     * Vanished before anything else handles the join - unless they may not
     * vanish any more: then nobody could see them, and they could not end it.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoinFirst(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (joining.remove(player.getUniqueId()) && player.hasPermission(ModerationPermissions.VANISH.value())) {
            runtimeState.setVanished(player.getUniqueId(), true);
        }
    }

    private boolean switchingServers(UUID playerId) {
        return network.enabled() && network.player(playerId)
                .filter(elsewhere -> !elsewhere.server().equalsIgnoreCase(network.serverName()))
                .isPresent();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(ModerationPermissions.BYPASS_VANISH.value())) {
            vanishService.revealAllTo(player);
        }
        if (runtimeState.isVanished(player.getUniqueId())) {
            vanishService.apply(player, true);
            if (vanishService.hideJoinMessageEnabled()) {
                event.joinMessage(null);
            }
        } else if (!player.isVisibleByDefault()) {
            // Left vanished and not restored: Paper saved "hidden by default" with the player's data.
            vanishService.apply(player, false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (runtimeState.isVanished(player.getUniqueId()) && vanishService.hideQuitMessageEnabled()) {
            event.quitMessage(null);
        }
        vanishService.clearRuntimeState(player);
    }
}
