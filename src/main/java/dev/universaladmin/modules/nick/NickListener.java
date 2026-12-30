package dev.universaladmin.modules.nick;

import com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent;
import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.login.NoAnswerException;
import dev.universaladmin.modules.nick.action.NickActions;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.Nicks;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Nicks across logins, translated into {@link NickService} calls:
 * <ul>
 *   <li>The stored nick is loaded while the player logs in (async, like the
 *       ban check) and put on first thing when they join - before Paper
 *       announces them, so nobody ever sees the real name, and before the
 *       other modules record them, which then ask
 *       {@link dev.universaladmin.core.PlayerNames#real} for the real one.
 *       With {@code nick.restore-on-rejoin} off only a server switch keeps
 *       it (same rule as vanish: still listed on another server = switching).</li>
 *   <li>A player whose real name is somebody's nick takes their name back:
 *       that nick ends, also the one somebody left under.</li>
 *   <li>For Paper the player has their own name while they respawn and from
 *       the moment they have left, see {@link NickService#respawning}.</li>
 *   <li>Death messages lose the UUID hover of nicked players.</li>
 * </ul>
 */
final class NickListener implements Listener {

    private final NickService nicks;
    private final NickRuntimeState state;
    private final Nicks view;
    private final NetworkService network;
    private final ActionExecutor actions;
    private final MessageService messages;
    private final LoginGuard guard;
    /** Pending players who come from another server of the network - their nick goes with them in any case. */
    private final Set<UUID> switching = ConcurrentHashMap.newKeySet();
    /** Whose nick ended while they were away, to tell them when they come back: they would take themselves for nicked. */
    private final Map<UUID, String> lost = new ConcurrentHashMap<>();

    NickListener(NickService nicks, NickRuntimeState state, Nicks view, NetworkService network, ActionExecutor actions,
            MessageService messages, LoginGuard guard) {
        this.nicks = nicks;
        this.state = state;
        this.view = view;
        this.network = network;
        this.actions = actions;
        this.messages = messages;
        this.guard = guard;
    }

    /** After the checks that may refuse the login - for who does not get in there is nothing to load. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        // Whatever an earlier login that never finished left behind.
        state.takePending(event.getUniqueId());
        switching.remove(event.getUniqueId());
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        UUID playerId = event.getUniqueId();
        try {
            Optional<NickRecord> stored = guard.await(nicks.stored(playerId));
            if (stored.isEmpty()) {
                return;
            }
            boolean fromOtherServer = network.enabled() && (elsewhere(network.player(playerId))
                    // The list is a few seconds old: whoever has just come to the other server is not on it yet.
                    || elsewhere(guard.await(network.locate(playerId).exceptionally(error -> Optional.empty()))));
            if (nicks.restoreOnRejoin() || fromOtherServer) {
                state.setPending(playerId, stored.get());
                if (fromOtherServer) {
                    switching.add(playerId);
                }
            } else {
                nicks.delete(playerId);
            }
        } catch (NoAnswerException e) {
            guard.incomplete(event, "Could not load the nick of " + event.getName() + " - they join without it", e);
        }
    }

    private boolean elsewhere(Optional<NetworkPlayer> listed) {
        return listed.filter(player -> !player.server().equalsIgnoreCase(network.serverName())).isPresent();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        releaseNameOf(player);
        Optional<NickRecord> pending = state.takePending(player.getUniqueId());
        boolean fromOtherServer = switching.remove(player.getUniqueId());
        if (pending.isPresent() && !fromOtherServer && !player.hasPermission(NickPermissions.USE.value())) {
            // May not nick themselves any more - and could not end it either, /unnick needs the same permission.
            nicks.delete(player.getUniqueId());
            player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("nick.lost-permission"), pending.get().name())));
            pending = Optional.empty();
        }
        if (pending.isPresent() && inUse(pending.get().name(), player.getUniqueId())) {
            // Someone really called that (or nicked so) arrived while they were away.
            nicks.delete(player.getUniqueId());
            player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("nick.lost-name"), pending.get().name())));
            pending = Optional.empty();
        }
        String gone = lost.remove(player.getUniqueId());
        if (gone != null && pending.isEmpty() && view.kept(player.getUniqueId()).isEmpty()) {
            player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("nick.lost-name"), gone)));
        }
        pending.ifPresent(nick -> {
            nicks.wear(player, nick);
            if (!player.hasPermission(NickPermissions.USE.value())) {
                state.broughtAlong(player.getUniqueId());
            }
            event.joinMessage(NickProfiles.joinMessage(event.joinMessage(), nick.name()));
        });
        nicks.arrive(player);
    }

    /** The joining player's own name is someone's nick - here, on another server or of somebody who left: that nick ends. */
    private void releaseNameOf(Player player) {
        view.keptByName(player.getName())
                .filter(nick -> !nick.playerId().equals(player.getUniqueId()))
                .ifPresent(nick -> {
                    if (view.nick(nick.playerId()).isEmpty()) {
                        lost.put(nick.playerId(), nick.name());
                    }
                    ActionContext system = new ActionContext(Actor.system("Nick"), Source.SYSTEM);
                    actions.execute(NickActions.CLEAR, system, new PlayerRef(nick.playerId(), nick.realName()));
                });
    }

    private boolean inUse(String name, UUID self) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.getUniqueId().equals(self) && online.getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return view.byName(name).filter(nick -> !nick.playerId().equals(self)).isPresent()
                || network.player(name).filter(elsewhere -> !self.equals(elsewhere.id())).isPresent();
    }

    /** Last of all: until then everybody on the server sees the nick, as they always do. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        nicks.respawning(event.getPlayer());
    }

    /**
     * A respawn that leads into another world can earn an advancement, which
     * everybody reads with the name the player has at that moment. Paper has
     * them in its index by then; 1.21.7 calls no event in between.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCriterion(PlayerAdvancementCriterionGrantEvent event) {
        nicks.respawned(event.getPlayer());
    }

    /** Comes before {@link #onRespawned} if they respawn in another world, and other plugins read the name here. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        nicks.respawned(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onRespawned(PlayerPostRespawnEvent event) {
        nicks.respawned(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Set<UUID> nicked = new HashSet<>();
        state.allActive().forEach(active -> nicked.add(active.nick().playerId()));
        if (!nicked.isEmpty()) {
            event.deathMessage(NickProfiles.withoutEntityHovers(event.deathMessage(), nicked));
        }
    }

    /** Last of all, like {@link #onRespawn}: whoever announces that somebody left reads the name everybody knows. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        // Not the pending nick: a second login throws the first session out while its own nick already waits.
        nicks.leave(event.getPlayer());
    }
}
