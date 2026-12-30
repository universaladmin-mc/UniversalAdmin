package dev.universaladmin.modules.players;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.player.Whereabouts;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;

/**
 * Application service for the Players module - the layer between frontends
 * (GUI/command/action) and {@link PlayerProfileRepository}. This is where
 * "what does it mean to see a player join" business logic lives, not in a
 * Bukkit {@code PlayerJoinEvent} listener.
 *
 * <p>{@link #snapshot} is the one method that reaches past the
 * repository into live Bukkit state - see {@link PlayerSnapshot}'s javadoc
 * for why that data isn't persisted. It always resolves online/offline on
 * the main thread first ({@link Bukkit#getPlayer(UUID)} touches live entity
 * state) and only hops onto the async executor for the offline,
 * file-backed {@link OfflinePlayer} read - see docs/architecture/threading.md.
 */
public final class PlayerService {

    private final PlayerProfileRepository repository;
    private final TaskScheduler scheduler;
    private final PlayerSessionTracker sessionTracker;
    private final NetworkService network;

    public PlayerService(PlayerProfileRepository repository, TaskScheduler scheduler, PlayerSessionTracker sessionTracker, NetworkService network) {
        this.repository = repository;
        this.scheduler = scheduler;
        this.sessionTracker = sessionTracker;
        this.network = network;
    }

    public CompletableFuture<PlayerProfile> getOrCreateProfile(UUID playerId, String currentName) {
        return seenNow(playerId, currentName, (known, now) -> known.withLastSeen(currentName, now));
    }

    /**
     * {@link #getOrCreateProfile} for somebody who has just come.
     *
     * @param fromOtherServer from one of this network: they were online already
     */
    public CompletableFuture<PlayerProfile> joined(UUID playerId, String currentName, boolean fromOtherServer) {
        return seenNow(playerId, currentName, (known, now) -> known.joined(currentName, now, fromOtherServer));
    }

    private CompletableFuture<PlayerProfile> seenNow(UUID playerId, String currentName, BiFunction<PlayerProfile, Instant, PlayerProfile> seen) {
        return repository.findById(playerId).thenCompose(existing -> {
            Instant now = Instant.now();
            return repository.save(existing.map(known -> seen.apply(known, now)).orElseGet(() -> PlayerProfile.firstVisit(playerId, currentName, now)));
        });
    }

    /**
     * Adds a profile for each player the database has never seen (imported
     * punishments), first join and last seen set to when the source last saw
     * them; known players are left unchanged. Several names for one UUID: the
     * most recent wins.
     */
    public CompletableFuture<Integer> addIfAbsent(Map<PlayerRef, Instant> lastSeen) {
        Map<UUID, PlayerProfile> profiles = new HashMap<>();
        lastSeen.forEach((player, seenAt) -> profiles.merge(player.id(),
                new PlayerProfile(player.id(), player.name(), seenAt, seenAt),
                (old, fresh) -> fresh.lastSeen().isAfter(old.lastSeen()) ? fresh : old));
        return repository.insertIfAbsent(profiles.values());
    }

    public CompletableFuture<Optional<PlayerProfile>> findProfile(UUID playerId) {
        return repository.findById(playerId);
    }

    /** The player currently known under exactly this name - see {@link PlayerProfileRepository#findByName}. */
    public CompletableFuture<Optional<PlayerProfile>> findProfileByName(String name) {
        return repository.findByName(name);
    }

    /**
     * {@code profiles} as {@code viewer} may read them: the list is one of
     * accounts, by their real names, and does not say of anybody that they
     * are online who is not to the viewer (see {@link #snapshot}). Main
     * thread only.
     */
    public List<PlayerProfile> readableBy(Player viewer, List<PlayerProfile> profiles, PlayerSort sort) {
        List<PlayerProfile> readable = new ArrayList<>();
        boolean changed = false;
        for (PlayerProfile profile : profiles) {
            boolean hidden = onlineUnknownTo(viewer, new PlayerRef(profile.id(), profile.lastKnownName()));
            readable.add(hidden ? profile.beforeThisVisit() : profile);
            changed |= hidden;
        }
        if (changed && sort == PlayerSort.LAST_SEEN_DESC) {
            readable.sort(Comparator.comparing(PlayerProfile::lastSeen).reversed());
        } else if (changed && sort == PlayerSort.LAST_SEEN_ASC) {
            readable.sort(Comparator.comparing(PlayerProfile::lastSeen));
        }
        return readable;
    }

    /** Whether {@code player} is online, here or on another server of the network, and {@code viewer} is not to know. */
    private boolean onlineUnknownTo(Player viewer, PlayerRef player) {
        if (viewer == null) {
            return false;
        }
        if (Bukkit.getPlayer(player.id()) != null) {
            return Whereabouts.here(viewer, player).isEmpty();
        }
        return network.enabled() && network.player(player.id()).isPresent() && Whereabouts.inNetwork(viewer, network, player).isEmpty();
    }

    /** Bounded/filtered/sorted profile lookup backing the Offline/Search/Recently-Seen GUI lists. */
    public CompletableFuture<List<PlayerProfile>> search(PlayerSearchQuery query) {
        return repository.search(query);
    }

    /**
     * Builds a {@link PlayerSnapshot} for the Profile page. Empty only if
     * nobody has ever seen {@code playerId} (not offline vs. online - both of
     * those produce a snapshot). A player this server does not know, but the
     * database does - from another server of the network or an import - gets
     * one with the few things a {@link PlayerProfile} holds.
     *
     * @param target by the name the viewer asked for or was shown
     * @param viewer who gets to see it: somebody they may not know to be
     *               online ({@link Whereabouts}) is offline to them, with what
     *               was known before they joined, and of a nick they may not
     *               look behind they get what belongs to the nick only (see
     *               {@link PlayerSnapshot#ofNick}); {@code null} for the
     *               console, which sees everyone
     */
    public CompletableFuture<Optional<PlayerSnapshot>> snapshot(PlayerRef target, Player viewer) {
        UUID playerId = target.id();
        CompletableFuture<Optional<PlayerSnapshot>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            Player online = Bukkit.getPlayer(playerId);
            boolean hidden = onlineUnknownTo(viewer, target);
            UnaryOperator<PlayerSnapshot> readable = viewer == null || PlayerNames.mayKnow(viewer, playerId) ? found -> found
                    : PlayerNames.isNickTo(viewer, target) ? found -> found.withName(target.name()).ofNick()
                    : found -> found.withName(target.name());
            if (online != null && !hidden) {
                PlayerSnapshot live = buildOnlineSnapshot(online);
                stored(playerId).thenAccept(profile -> future.complete(Optional.of(readable.apply(profile.map(live::since).orElse(live)))));
                return;
            }
            // Of somebody hidden the server itself would say "last seen now".
            CompletableFuture<Optional<PlayerSnapshot>> known = online != null
                    ? CompletableFuture.completedFuture(sessionTracker.before(playerId).map(before -> hiddenSnapshot(online, before)))
                    : scheduler.supplyAsync(() -> buildOfflineSnapshot(playerId));
            known.thenCompose(server -> server.isPresent()
                    ? stored(playerId).thenApply(profile -> Optional.of(profile.map(found -> corrected(server.get(), found, hidden)).orElse(server.get())))
                    : repository.findById(playerId).thenApply(profile -> profile.map(found -> storedSnapshot(hidden ? found.beforeThisVisit() : found))))
                    .whenComplete((snapshot, error) -> {
                if (error != null) {
                    future.completeExceptionally(error);
                } else {
                    future.complete(snapshot.map(readable));
                }
            });
        });
        return future;
    }

    /** What the server knows about somebody who is not here - it may call them by a nick, and does not know the rest of the network. */
    private static PlayerSnapshot corrected(PlayerSnapshot server, PlayerProfile stored, boolean hidden) {
        PlayerSnapshot corrected = server.since(stored).withName(stored.lastKnownName());
        return hidden ? corrected.withLastSeen(stored.beforeThisVisit().lastSeen()) : corrected;
    }

    /**
     * What the database has on top of what Bukkit knows about a player. Never
     * fails and never waits long: a profile page without it is better than none.
     */
    private CompletableFuture<Optional<PlayerProfile>> stored(UUID playerId) {
        return repository.findById(playerId).copy().completeOnTimeout(Optional.empty(), 2, TimeUnit.SECONDS)
                .exceptionally(error -> Optional.empty());
    }

    private PlayerSnapshot buildOnlineSnapshot(Player player) {
        Location location = player.getLocation();
        Location respawn = player.getRespawnLocation();
        List<PotionEffect> effects = List.copyOf(player.getActivePotionEffects());
        long firstPlayed = player.getFirstPlayed();
        return new PlayerSnapshot(
                player.getUniqueId(),
                player.getName(),
                true,
                firstPlayed > 0 ? Instant.ofEpochMilli(firstPlayed) : null,
                Instant.now(),
                playtime(player),
                sessionTracker.sessionDuration(player.getUniqueId()).orElse(null),
                location.getWorld() != null ? location.getWorld().getName() : null,
                location.getX(),
                location.getY(),
                location.getZ(),
                player.getGameMode(),
                player.getHealth(),
                maxHealthOf(player),
                player.getFoodLevel(),
                player.getSaturation(),
                player.getExp(),
                player.getLevel(),
                player.getPing(),
                player.locale().toString(),
                effects,
                respawn != null ? formatLocation(respawn) : null);
    }

    private Optional<PlayerSnapshot> buildOfflineSnapshot(UUID playerId) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(playerId);
        if (!offline.hasPlayedBefore()) {
            return Optional.empty();
        }
        long firstPlayed = offline.getFirstPlayed();
        long lastSeen = offline.getLastSeen();
        Location respawn = offline.getRespawnLocation();
        return Optional.of(offlineSnapshot(
                playerId,
                PlayerNames.of(playerId),
                firstPlayed > 0 ? Instant.ofEpochMilli(firstPlayed) : null,
                lastSeen > 0 ? Instant.ofEpochMilli(lastSeen) : null,
                playtime(offline),
                respawn != null ? formatLocation(respawn) : null));
    }

    /** Somebody who is here, as the server would describe them if they were not. */
    private static PlayerSnapshot hiddenSnapshot(Player player, PlayerSessionTracker.Before before) {
        long firstPlayed = player.getFirstPlayed();
        Location respawn = player.getRespawnLocation();
        Instant firstJoin = firstPlayed > 0 ? Instant.ofEpochMilli(firstPlayed) : null;
        return offlineSnapshot(player.getUniqueId(), PlayerNames.real(player),
                firstJoin, before.seen() != null ? before.seen() : firstJoin, before.playtime(),
                respawn != null ? formatLocation(respawn) : null);
    }

    static Duration playtime(OfflinePlayer player) {
        // Despite its name, PLAY_ONE_MINUTE is tracked in ticks (1/20s),
        // same unit as every other Bukkit tick-based statistic.
        return Duration.ofSeconds(player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L);
    }

    private static PlayerSnapshot storedSnapshot(PlayerProfile profile) {
        return offlineSnapshot(profile.id(), profile.lastKnownName(), profile.firstJoin(), profile.lastSeen(), null, null);
    }

    private static PlayerSnapshot offlineSnapshot(
            UUID playerId, String name, Instant firstJoin, Instant lastSeen, Duration totalPlaytime, String respawnLocation) {
        return new PlayerSnapshot(
                playerId,
                name,
                false,
                firstJoin,
                lastSeen,
                totalPlaytime,
                null,
                null, null, null, null,
                null,
                null, null,
                null, null,
                null, null,
                null,
                null,
                List.of(),
                respawnLocation);
    }

    private static Double maxHealthOf(Player player) {
        var attribute = player.getAttribute(Attribute.MAX_HEALTH);
        return attribute != null ? attribute.getValue() : null;
    }

    private static String formatLocation(Location location) {
        String world = location.getWorld() != null ? location.getWorld().getName() : "?";
        return String.format(Locale.ROOT, "%s @ %.1f, %.1f, %.1f", world, location.getX(), location.getY(), location.getZ());
    }
}
