package dev.universaladmin.modules.nick;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Puts nicks on and takes them off ({@link NickProfiles}), keeps
 * {@code ua_nicks} and the {@link NickRuntimeState} in step, and tells the
 * other servers of a network. Methods taking a {@link Player} run on the
 * main thread; storage runs async.
 */
public final class NickService {

    /** A nick was set or removed on one server - the others reload that player's row. */
    static final String NETWORK_TOPIC = "core:nick";

    private final NickRepository repository;
    private final NickRuntimeState state;
    private final NetworkService network;
    private final SettingsService settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final Plugin plugin;
    private final Logger logger;
    /** Who a nicked player was hidden from when they left - shown to them again when the player comes back. */
    private final Map<UUID, Set<UUID>> hiddenAtQuit = new ConcurrentHashMap<>();
    /** Who a nicked player is hidden from between {@link #respawning} and {@link #respawned}. */
    private final Map<UUID, Set<UUID>> respawning = new HashMap<>();

    NickService(NickRepository repository, NickRuntimeState state, NetworkService network, SettingsService settings,
            MessageService messages, TaskScheduler scheduler, Plugin plugin, Logger logger) {
        this.repository = repository;
        this.state = state;
        this.network = network;
        this.settings = settings;
        this.messages = messages;
        this.scheduler = scheduler;
        this.plugin = plugin;
        this.logger = logger;
    }

    public Optional<NickRecord> active(UUID playerId) {
        return state.active(playerId).map(NickRuntimeState.Active::nick);
    }

    public boolean restoreOnRejoin() {
        return settings.get(NickSettings.RESTORE_ON_REJOIN);
    }

    /** Shows {@code player} under {@code nick} from now on - a second nick replaces the first. Main thread only. */
    public void wear(Player player, NickRecord nick) {
        Optional<NickRuntimeState.Active> current = state.active(player.getUniqueId());
        PlayerProfile real = current.map(NickRuntimeState.Active::realProfile).orElseGet(player::getPlayerProfile);
        Component realDisplayName = current.map(NickRuntimeState.Active::realDisplayName).orElseGet(player::displayName);
        state.activate(player.getUniqueId(), current.map(active -> active.with(nick))
                .orElseGet(() -> new NickRuntimeState.Active(nick, real, realDisplayName)));
        NickProfiles.wear(player, NickProfiles.disguise(real, nick));
    }

    /** Shows {@code player} as themselves again; the stored nick is left alone. Main thread only. */
    public Optional<NickRecord> takeOff(Player player) {
        Optional<NickRuntimeState.Active> active = state.deactivate(player.getUniqueId());
        active.ifPresent(nick -> NickProfiles.giveBack(player, nick));
        return active.map(NickRuntimeState.Active::nick);
    }

    /**
     * Called while {@code player} quits, before Paper takes them out of its
     * index of names and saves their data: both go by the name of the profile
     * they have at that moment, and what is saved is what every plugin that
     * asks for an offline player is told. Main thread only.
     */
    public void leave(Player player) {
        state.deactivate(player.getUniqueId()).ifPresent(active -> {
            Set<UUID> viewers = hide(player);
            viewers.addAll(Objects.requireNonNullElse(respawning.remove(player.getUniqueId()), Set.of()));
            hiddenAtQuit.put(player.getUniqueId(), viewers);
            NickProfiles.giveBack(player, active);
        });
    }

    /** Shows {@code player} again to whoever they were hidden from when they last left nicked. Main thread only. */
    public void arrive(Player player) {
        show(player, hiddenAtQuit.remove(player.getUniqueId()));
    }

    /**
     * Called right before {@code player} respawns. Paper takes them out of its
     * index of names for that and puts them in again, by the name their
     * profile has then: with the nick on it would know them by both names
     * from there on, and find them by the nick long after it has ended or is
     * somebody else's. So they respawn under their own name, which nobody gets
     * to see. Main thread only.
     */
    public void respawning(Player player) {
        state.active(player.getUniqueId()).filter(active -> !respawning.containsKey(player.getUniqueId())).ifPresent(active -> {
            respawning.put(player.getUniqueId(), hide(player));
            player.setPlayerProfile(active.realProfile());
            // In case the respawn does not come to an end.
            scheduler.runOnMainThread(() -> respawned(player));
        });
    }

    /** Puts the nick back on after {@link #respawning}. Main thread only. */
    public void respawned(Player player) {
        Set<UUID> viewers = respawning.remove(player.getUniqueId());
        if (viewers != null) {
            state.active(player.getUniqueId())
                    .ifPresent(active -> player.setPlayerProfile(NickProfiles.disguise(active.realProfile(), active.nick())));
            show(player, viewers);
        }
    }

    /**
     * Hides {@code player} from everyone, so that nobody sees the real name
     * flash up - per viewer, as Paper would save a "hidden by default" in the
     * player's data.
     *
     * @return who did see them
     */
    private Set<UUID> hide(Player player) {
        Set<UUID> viewers = new HashSet<>();
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.equals(player) && viewer.canSee(player)) {
                viewer.hidePlayer(plugin, player);
                viewers.add(viewer.getUniqueId());
            }
        }
        return viewers;
    }

    private void show(Player player, Set<UUID> viewers) {
        if (viewers == null) {
            return;
        }
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) {
                viewer.showPlayer(plugin, player);
            }
        }
    }

    /** Stores {@code nick} (replacing the player's previous one) and tells the network. */
    public CompletableFuture<NickRecord> save(NickRecord nick) {
        return repository.save(nick).thenApply(saved -> {
            state.store(saved);
            announce(saved.playerId(), "set");
            return saved;
        });
    }

    /** Deletes the player's stored nick and tells the network. */
    public CompletableFuture<Void> delete(UUID playerId) {
        return repository.deleteById(playerId).thenRun(() -> {
            state.forget(playerId);
            announce(playerId, "clear");
        });
    }

    public CompletableFuture<Optional<NickRecord>> stored(UUID playerId) {
        return repository.findById(playerId);
    }

    public CompletableFuture<Optional<NickRecord>> storedByName(String name) {
        return repository.findByName(name);
    }

    /** Reloads every stored nick - the other servers' nicks, and a safety net for missed network messages. */
    public void reload() {
        repository.findAll().whenComplete((nicks, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Could not reload the nicks", error);
            } else {
                state.replaceStored(nicks);
            }
        });
    }

    /** Puts every stored nick back on its player - for players who are online when the module starts. */
    public void wearStored() {
        repository.findAll().whenComplete((nicks, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Could not load the nicks", error);
                return;
            }
            state.replaceStored(nicks);
            scheduler.runOnMainThread(() -> nicks.forEach(nick -> {
                Player player = Bukkit.getPlayer(nick.playerId());
                if (player != null && state.active(nick.playerId()).isEmpty()) {
                    wear(player, nick);
                    if (!player.hasPermission(NickPermissions.USE.value())) {
                        // Whether they brought it along nobody knows any more: in doubt it stays.
                        state.broughtAlong(nick.playerId());
                    }
                }
            }));
        });
    }

    /**
     * Takes every nick off before the module stops - they come back when it
     * starts again. If the whole server stops, nobody is to see the real names
     * in the last moment: nicked players are hidden first. Main thread only.
     */
    public void takeAllOff() {
        for (NickRuntimeState.Active active : state.allActive()) {
            Player player = Bukkit.getPlayer(active.nick().playerId());
            if (player != null) {
                if (Bukkit.isStopping()) {
                    hideForGood(player);
                }
                takeOff(player);
            }
        }
    }

    /** Without naming the plugin, unlike {@link #hide}: Paper refuses that to one that is being disabled. */
    @SuppressWarnings("deprecation")
    private static void hideForGood(Player player) {
        Bukkit.getOnlinePlayers().stream().filter(viewer -> !viewer.equals(player)).forEach(viewer -> viewer.hidePlayer(player));
    }

    /** Another server changed a nick: reload the row, and take the nick off here if it was removed there. */
    void onNetworkChange(NetworkMessage message) {
        UUID playerId;
        try {
            playerId = UUID.fromString(message.get("player", ""));
        } catch (IllegalArgumentException e) {
            return;
        }
        repository.findById(playerId).whenComplete((stored, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Could not reload the nick of " + playerId, error);
                return;
            }
            stored.ifPresentOrElse(state::store, () -> state.forget(playerId));
            if (stored.isEmpty()) {
                scheduler.runOnMainThread(() -> {
                    Player player = Bukkit.getPlayer(playerId);
                    if (player != null && takeOff(player).isPresent()) {
                        player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("nick.removed-by-staff"))));
                    }
                });
            }
        });
    }

    private void announce(UUID playerId, String change) {
        network.publish(NETWORK_TOPIC, Map.of("player", playerId.toString(), "change", change));
    }
}
