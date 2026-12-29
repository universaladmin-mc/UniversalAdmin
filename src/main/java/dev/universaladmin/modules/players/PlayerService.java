package dev.universaladmin.modules.players;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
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
 * <p>{@link #snapshot(UUID)} is the one method that reaches past the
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

    public PlayerService(PlayerProfileRepository repository, TaskScheduler scheduler, PlayerSessionTracker sessionTracker) {
        this.repository = repository;
        this.scheduler = scheduler;
        this.sessionTracker = sessionTracker;
    }

    public CompletableFuture<PlayerProfile> getOrCreateProfile(UUID playerId, String currentName) {
        return repository.findById(playerId).thenCompose(existing -> {
            Instant now = Instant.now();
            PlayerProfile profile = existing
                    .map(p -> p.withLastSeen(currentName, now))
                    .orElseGet(() -> new PlayerProfile(playerId, currentName, now, now));
            return repository.save(profile);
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
            Optional<Instant> seen = Bukkit.getPlayer(profile.id()) == null
                    || Arguments.onlinePlayer(viewer, new PlayerRef(profile.id(), profile.lastKnownName())).isPresent()
                    ? Optional.empty()
                    : sessionTracker.before(profile.id()).map(PlayerSessionTracker.Before::seen);
            readable.add(seen.map(before -> new PlayerProfile(profile.id(), profile.lastKnownName(), profile.firstJoin(), before)).orElse(profile));
            changed |= seen.isPresent();
        }
        if (changed && sort == PlayerSort.LAST_SEEN_DESC) {
            readable.sort(Comparator.comparing(PlayerProfile::lastSeen).reversed());
        } else if (changed && sort == PlayerSort.LAST_SEEN_ASC) {
            readable.sort(Comparator.comparing(PlayerProfile::lastSeen));
        }
        return readable;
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
     * @param viewer who gets to see it: somebody they may not know to be here
     *               ({@link Arguments#onlinePlayer(CommandSender, PlayerRef)}: vanished, or nicked and asked for
     *               by the real name) is offline to them, with what was known before they joined; {@code null}
     *               for the console, which sees everyone
     */
    public CompletableFuture<Optional<PlayerSnapshot>> snapshot(PlayerRef target, Player viewer) {
        UUID playerId = target.id();
        CompletableFuture<Optional<PlayerSnapshot>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            Player online = Bukkit.getPlayer(playerId);
            boolean hidden = online != null && viewer != null && Arguments.onlinePlayer(viewer, target).isEmpty();
            boolean named = viewer == null || PlayerNames.mayKnow(viewer, playerId);
            if (online != null && !hidden) {
                withStoredFirstJoin(buildOnlineSnapshot(online)).thenAccept(snapshot -> future.complete(Optional.of(snapshot)));
                return;
            }
            // Of somebody hidden the server itself would say "last seen now".
            CompletableFuture<Optional<PlayerSnapshot>> known = hidden
                    ? CompletableFuture.completedFuture(sessionTracker.before(playerId).map(before -> hiddenSnapshot(online, before)))
                    : scheduler.supplyAsync(() -> buildOfflineSnapshot(playerId));
            known.thenCompose(snapshot -> snapshot.isPresent()
                    ? withStoredFirstJoin(snapshot.get()).thenApply(Optional::of)
                    : repository.findById(playerId).thenApply(profile -> profile.map(PlayerService::storedSnapshot)))
                    .whenComplete((snapshot, error) -> {
                if (error != null) {
                    future.completeExceptionally(error);
                } else {
                    future.complete(named ? snapshot : snapshot.map(found -> found.withName(target.name())));
                }
            });
        });
        return future;
    }

    /**
     * Bukkit knows when somebody first joined <em>this</em> server; the
     * database may know them longer - from another server of the network, or
     * from before the world was reset. Never fails and never waits long: a
     * profile without the older date is better than none.
     */
    private CompletableFuture<PlayerSnapshot> withStoredFirstJoin(PlayerSnapshot snapshot) {
        return repository.findById(snapshot.id()).copy().completeOnTimeout(Optional.empty(), 2, TimeUnit.SECONDS)
                .handle((profile, error) -> error != null ? snapshot : profile.map(PlayerProfile::firstJoin)
                        .filter(stored -> snapshot.firstJoin() == null || stored.isBefore(snapshot.firstJoin()))
                        .map(snapshot::withFirstJoin).orElse(snapshot));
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
                offline.getName() != null ? offline.getName() : playerId.toString(),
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
