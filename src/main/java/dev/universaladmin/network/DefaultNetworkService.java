package dev.universaladmin.network;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.config.ServerSetting;
import dev.universaladmin.network.NetworkRepository.MessageRow;
import dev.universaladmin.network.NetworkRepository.PlayerRow;
import dev.universaladmin.network.NetworkRepository.ServerRow;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseOutage;
import java.lang.reflect.Type;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * The {@link NetworkService}. With network mode on, it
 * <ul>
 *   <li>writes this server's heartbeat (players, TPS, version) every
 *       {@link #HEARTBEAT_TICKS} and keeps an in-memory snapshot of every
 *       server and player, refreshed just as often - {@link #servers()} and
 *       {@link #players()} never touch the database, {@link #locate} reads
 *       it again;</li>
 *   <li>fetches messages from the other servers every
 *       {@code network.poll-interval} and hands them to the subscribed
 *       listeners on the main thread;</li>
 *   <li>talks to the proxy through {@link ProxyChannel}.</li>
 * </ul>
 * With network mode off every method still works and describes just this
 * server, so callers never branch on it.
 *
 * <p>Message ids come from an auto-increment column. Two servers inserting
 * at the same time can commit out of id order, so each poll looks back
 * {@link #ID_LOOKBACK} ids and skips the ones it already delivered.
 */
public final class DefaultNetworkService implements NetworkService {

    static final String ARRIVAL_TOPIC = "core.arrival";

    private static final long HEARTBEAT_TICKS = 100L;
    private static final long PRUNE_TICKS = 20L * 60;
    private static final long PROXY_LIST_TICKS = 20L * 30;
    private static final Duration SERVER_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration SERVER_FORGET = Duration.ofMinutes(10);
    private static final Duration MESSAGE_LIFETIME = Duration.ofMinutes(5);
    private static final Duration ARRIVAL_LIFETIME = Duration.ofMinutes(1);
    private static final int POLL_LIMIT = 500;
    /** Somebody waits for the answer - the pool itself gives up later. */
    private static final Duration LOCATE_TIMEOUT = Duration.ofSeconds(5);
    /** Clocks further apart than this are worth a line in the log. */
    private static final Duration CLOCK_WARNING = Duration.ofSeconds(10);
    private static final Type PAYLOAD_TYPE = new TypeToken<Map<String, String>>() { }.getType();

    private final Clock clock;
    private final Plugin plugin;
    private final NetworkRepository repository;
    private final TaskScheduler scheduler;
    private final Logger logger;
    private final String version;
    private final boolean enabled;
    private final Duration pollInterval;
    private final BooleanSupplier listOtherServers;
    private final Instant startedAt = Instant.now();
    private final Gson gson = new Gson();
    private final ProxyChannel proxy;
    /** Whether a player on this server is vanished - asked of the Moderation module's {@code PlayerStatus}. */
    private final Predicate<UUID> locallyVanished;
    private final Map<String, List<NetworkListener>> listeners = new ConcurrentHashMap<>();
    private final Map<UUID, Arrival> arrivals = new ConcurrentHashMap<>();
    /** Who is on this server, as the others are told. */
    private final Map<UUID, PlayerRow> present = new ConcurrentHashMap<>();
    /** What the next write tells the others, {@code null} if it is on its way already. */
    private final AtomicReference<Report> newest = new AtomicReference<>();
    /** The last thing this server writes about itself, see {@link #inOrder}. */
    private CompletableFuture<Void> lastWrite = CompletableFuture.completedFuture(null);
    private final MessageCursor cursor = new MessageCursor();
    private final AtomicBoolean heartbeatFailed = new AtomicBoolean();
    private final AtomicLong listReads = new AtomicLong();
    /** The read the snapshots are from - an older one that comes in later changes nothing. */
    private long shownRead;
    private final List<BukkitTask> tasks = new ArrayList<>();

    private final RememberedServerName rememberedName;
    private volatile String serverName;
    /** From the config, from the proxy or remembered - not the stand-in made of the port. */
    private volatile boolean nameKnown;
    /** Nothing left to ask the proxy. */
    private volatile boolean nameConfirmed;
    private volatile List<NetworkServer> serverSnapshot = List.of();
    private volatile List<NetworkPlayer> playerSnapshot = List.of();
    private volatile Set<UUID> vanishedSnapshot = Set.of();
    private volatile Map<String, List<String>> proxySnapshot = Map.of();
    private volatile boolean polling;
    /** See {@link NetworkRepository#clockOffset()}. */
    private volatile Duration clockOffset = Duration.ZERO;
    private volatile boolean clockWarned;

    private record Arrival(ArrivalTarget target, Instant expiresAt) {
    }

    private record Report(ServerRow server, List<PlayerRow> players) {
    }

    /**
     * @param enabled          network mode requested and a shared MySQL/MariaDB database in use
     * @param configuredName   {@code network.server-name}; empty = what the proxy said last time, and ask it once a player joins
     * @param listOtherServers {@code network.list-other-servers}, asked every time - it can change with a reload
     * @param locallyVanished  whether a player on this server is vanished
     */
    public DefaultNetworkService(
            Plugin plugin, NetworkRepository repository, TaskScheduler scheduler, Logger logger, String version,
            boolean enabled, String configuredName, Duration pollInterval, BooleanSupplier listOtherServers,
            Predicate<UUID> locallyVanished) {
        this(plugin, repository, scheduler, logger, version, enabled, configuredName, pollInterval, listOtherServers, locallyVanished,
                Clock.systemUTC());
    }

    /** @param clock this server's, which may differ from that of the database server */
    DefaultNetworkService(
            Plugin plugin, NetworkRepository repository, TaskScheduler scheduler, Logger logger, String version,
            boolean enabled, String configuredName, Duration pollInterval, BooleanSupplier listOtherServers,
            Predicate<UUID> locallyVanished, Clock clock) {
        this.clock = clock;
        this.plugin = plugin;
        this.repository = repository;
        this.scheduler = scheduler;
        this.logger = logger;
        this.version = version;
        this.enabled = enabled;
        this.pollInterval = pollInterval;
        this.listOtherServers = listOtherServers;
        this.proxy = new ProxyChannel(plugin, logger);
        this.locallyVanished = locallyVanished;
        boolean named = configuredName != null && !configuredName.isBlank();
        int port = plugin.getServer().getPort();
        this.rememberedName = new RememberedServerName(plugin.getDataFolder().toPath(), port, logger);
        Optional<String> known = named ? Optional.of(configuredName) : enabled ? rememberedName.read() : Optional.empty();
        this.serverName = known.orElse("server-" + port);
        this.nameKnown = known.isPresent();
        this.nameConfirmed = named;
    }

    /** Starts the heartbeat, the message polling and the proxy channel. */
    public void start() {
        proxy.register();
        if (!enabled) {
            return;
        }
        if (!proxy.behindProxy()) {
            ServerSetting bungeeCord = proxy.setup().bungeeCordSetting();
            logger.warning(() -> "Network mode is on, but this server is not set up for a proxy (Velocity forwarding in "
                    + "config/paper-global.yml, or " + bungeeCord.path() + " in " + bungeeCord.file()
                    + ") - moving players between servers will not work.");
        }
        logger.info(() -> "Network mode: this server is '" + serverName + "'"
                + (nameConfirmed ? "." : nameKnown ? ", as the proxy called it last time."
                : " until the proxy tells its real name (set network.server-name to skip this)."));
        if (plugin.getServer().getPluginManager().getPlugin("LuckPerms") == null) {
            // OP and permissions.yml are per server - the most common surprise in a new network.
            logger.info("Network mode: OP and permissions count per server. To give staff the same rights on every server "
                    + "and on the proxy, use a permissions plugin such as LuckPerms with one shared database - see "
                    + "docs/user/network.md, \"Permissions\".");
        }
        // Now, before the modules load what they keep in memory: whatever
        // changes from here on reaches them as a message. If it fails, the
        // first poll tries again.
        repository.latestMessageId().thenAccept(cursor::start).exceptionally(error -> null);
        CompletableFuture<List<ServerRow>> known = repository.servers();
        readClock().thenCombine(known, (ignored, rows) -> rows).thenAccept(rows -> rows.stream()
                .filter(row -> row.name().equals(serverName) && row.lastSeen().isAfter(networkNow().minus(SERVER_TIMEOUT)))
                .findFirst()
                .ifPresent(row -> logger.warning("Another server already reports itself as '" + serverName
                        + "' - give every server its own network.server-name.")));
        subscribe(ARRIVAL_TOPIC, this::onArrivalMessage);

        long pollTicks = Math.max(5L, pollInterval.toMillis() / 50L);
        tasks.add(repeat(this::heartbeat, 1L, HEARTBEAT_TICKS));
        tasks.add(repeat(this::refresh, 20L, HEARTBEAT_TICKS));
        tasks.add(repeat(this::poll, 40L, pollTicks));
        tasks.add(repeat(this::prune, PRUNE_TICKS, PRUNE_TICKS));
        tasks.add(repeat(this::refreshProxyList, 100L, PROXY_LIST_TICKS));
    }

    /** Now, as the database server's clock has it. */
    private Instant networkNow() {
        return clock.instant().plus(clockOffset);
    }

    private CompletableFuture<Void> readClock() {
        return repository.clockOffset().handle((offset, error) -> {
            if (error != null) {
                logger.log(Level.FINE, "Network mode: could not read the database server's clock", error);
                return null;
            }
            clockOffset = offset;
            if (offset.abs().compareTo(CLOCK_WARNING) > 0 && !clockWarned) {
                clockWarned = true;
                logger.warning("The clock of this server and the one of the database server are " + offset.abs().toSeconds()
                        + " seconds apart. Network mode makes up for it, but the times of bans and audit log entries "
                        + "follow this server's clock - set both with a time service (NTP).");
            }
            return null;
        });
    }

    /** Stops everything and removes this server from the network list. */
    public void stop() {
        tasks.forEach(BukkitTask::cancel);
        tasks.clear();
        proxy.unregister();
        if (enabled) {
            try {
                inOrder(() -> repository.removeServer(serverName)).get(3, TimeUnit.SECONDS);
            } catch (Exception e) {
                logger.log(Level.FINE, "Network mode: could not remove this server on shutdown", e);
            }
        }
    }

    private BukkitTask repeat(Runnable task, long delay, long period) {
        return plugin.getServer().getScheduler().runTaskTimer(plugin, task, delay, period);
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    /** How this server is set up for a proxy in front of it, with or without network mode. */
    public ProxySetup proxySetup() {
        return proxy.setup();
    }

    /**
     * Whether {@link #serverName()} is the name the other servers know this
     * one by. Without {@code network.server-name} it is a provisional one
     * from the start until a player joins and the proxy can be asked.
     */
    public boolean nameConfirmed() {
        return nameConfirmed;
    }

    public Instant startedAt() {
        return startedAt;
    }

    @Override
    public String serverName() {
        return serverName;
    }

    @Override
    public boolean serverNameKnown() {
        return !enabled || nameKnown;
    }

    @Override
    public List<NetworkServer> servers() {
        if (!enabled) {
            return List.of(localServer());
        }
        List<NetworkServer> servers = new ArrayList<>(serverSnapshot);
        Set<String> known = new java.util.HashSet<>();
        servers.forEach(server -> known.add(server.name().toLowerCase(Locale.ROOT)));
        proxySnapshot.forEach((name, players) -> {
            if (!known.contains(name.toLowerCase(Locale.ROOT))) {
                servers.add(new NetworkServer(name, false, true, players.size(), 0, 0, null, null));
            }
        });
        servers.sort(Comparator.comparing(NetworkServer::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(servers);
    }

    @Override
    public List<NetworkPlayer> players() {
        if (!enabled) {
            return localPlayers();
        }
        List<NetworkPlayer> players = new ArrayList<>(playerSnapshot);
        Set<String> uaServers = new java.util.HashSet<>();
        serverSnapshot.forEach(server -> uaServers.add(server.name().toLowerCase(Locale.ROOT)));
        proxySnapshot.forEach((server, names) -> {
            if (!uaServers.contains(server.toLowerCase(Locale.ROOT))) {
                names.forEach(name -> players.add(new NetworkPlayer(null, name, server, null)));
            }
        });
        players.sort(Comparator.comparing(NetworkPlayer::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(players);
    }

    @Override
    public Optional<NetworkPlayer> player(UUID playerId) {
        Player local = Bukkit.getPlayer(playerId);
        if (local != null) {
            return Optional.of(new NetworkPlayer(local.getUniqueId(), local.getName(), serverName, joinedAt(local)));
        }
        return enabled ? playerSnapshot.stream().filter(player -> playerId.equals(player.id())).findFirst() : Optional.empty();
    }

    @Override
    public Optional<NetworkPlayer> player(String name) {
        Optional<Player> local = Arguments.onlinePlayer(name);
        if (local.isPresent()) {
            return player(local.get().getUniqueId());
        }
        return enabled ? players().stream().filter(player -> player.name().equalsIgnoreCase(name)).findFirst() : Optional.empty();
    }

    @Override
    public CompletableFuture<Optional<NetworkPlayer>> locate(UUID playerId) {
        return located(() -> player(playerId));
    }

    @Override
    public CompletableFuture<Optional<NetworkPlayer>> locate(String name) {
        return located(() -> player(name));
    }

    /** What {@code lookup} finds after everybody's server was read again - right away for somebody who is here. */
    private CompletableFuture<Optional<NetworkPlayer>> located(Supplier<Optional<NetworkPlayer>> lookup) {
        Optional<NetworkPlayer> known = lookup.get();
        if (!enabled || known.map(NetworkPlayer::id).map(Bukkit::getPlayer).isPresent()) {
            return CompletableFuture.completedFuture(known);
        }
        return readList().orTimeout(LOCATE_TIMEOUT.toSeconds(), TimeUnit.SECONDS)
                .exceptionallyCompose(error -> CompletableFuture.failedFuture(error instanceof TimeoutException
                        ? new IllegalStateException("The database did not say within " + LOCATE_TIMEOUT.toSeconds()
                                + " seconds who is on which server", error)
                        : error))
                // Who is not here in spite of what the list says has left this very moment.
                .thenApply(ignored -> lookup.get().filter(player -> player.id() == null
                        || !player.server().equalsIgnoreCase(serverName) || Bukkit.getPlayer(player.id()) != null));
    }

    @Override
    public boolean vanished(UUID playerId) {
        if (Bukkit.getPlayer(playerId) != null) {
            return locallyVanished.test(playerId);
        }
        return enabled && vanishedSnapshot.contains(playerId);
    }

    @Override
    public void publish(String topic, Map<String, String> payload) {
        publish(topic, payload, null);
    }

    @Override
    public void publish(String topic, Map<String, String> payload, String server) {
        if (!enabled) {
            return;
        }
        repository.publish(serverName, server, topic, gson.toJson(payload), networkNow()).exceptionally(error -> {
            logger.log(Level.WARNING, "Network mode: could not send '" + topic + "' to the other servers", error);
            return null;
        });
    }

    @Override
    public void subscribe(String topic, NetworkListener listener) {
        listeners.computeIfAbsent(topic, ignored -> new CopyOnWriteArrayList<>()).add(listener);
    }

    @Override
    public void unsubscribe(String topic, NetworkListener listener) {
        List<NetworkListener> list = listeners.get(topic);
        if (list != null) {
            list.remove(listener);
        }
    }

    @Override
    public CompletableFuture<Boolean> connect(Player player, String server) {
        if (!proxy.behindProxy()) {
            return CompletableFuture.completedFuture(false);
        }
        return scheduler.supplyOnMainThread(() -> {
            proxy.connect(player, server);
            return true;
        });
    }

    @Override
    public CompletableFuture<Boolean> connectOther(Player carrier, String playerName, String server) {
        if (!proxy.behindProxy()) {
            return CompletableFuture.completedFuture(false);
        }
        return scheduler.supplyOnMainThread(() -> {
            proxy.connectOther(carrier, playerName, server);
            return true;
        });
    }

    @Override
    public void disconnect(Player player, Component reason) {
        scheduler.runOnMainThread(() -> {
            if (!player.isOnline()) {
                return;
            }
            if (!proxy.behindProxy()) {
                player.kick(reason);
                return;
            }
            proxy.kick(player, reason);
            // The proxy normally closes the connection right away; if it
            // ignored the request (old proxy, channel disabled), this
            // server's own kick still makes sure the player is gone.
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    player.kick(reason);
                }
            }, 20L);
        });
    }

    @Override
    public CompletableFuture<Boolean> sendTo(Player player, String server, ArrivalTarget target) {
        if (server.equalsIgnoreCase(serverName)) {
            return scheduler.supplyOnMainThread(() -> {
                expectArrival(player.getUniqueId(), target);
                applyArrival(player);
                return true;
            });
        }
        if (!proxy.behindProxy()) {
            return CompletableFuture.completedFuture(false);
        }
        announceArrival(player.getUniqueId(), target, server);
        return connect(player, server);
    }

    @Override
    public CompletableFuture<Boolean> bring(Player destination, NetworkPlayer target) {
        if (target.server().equalsIgnoreCase(serverName) && target.id() != null) {
            return scheduler.supplyOnMainThread(() -> {
                Player local = Bukkit.getPlayer(target.id());
                if (local == null) {
                    return false;
                }
                local.eject(); // the server refuses to teleport someone who carries a passenger
                local.teleportAsync(destination.getLocation());
                return true;
            });
        }
        if (!proxy.behindProxy()) {
            return CompletableFuture.completedFuture(false);
        }
        if (target.id() != null) {
            expectArrival(target.id(), new ArrivalTarget.ToPlayer(destination.getUniqueId()));
        }
        return connectOther(destination, target.name(), serverName);
    }

    /** Remembers that {@code playerId}, about to join this server, should be teleported to {@code target}. */
    private void expectArrival(UUID playerId, ArrivalTarget target) {
        arrivals.put(playerId, new Arrival(target, Instant.now().plus(ARRIVAL_LIFETIME)));
        // Already here (the message was slower than the player)? Then now.
        scheduler.runOnMainThread(() -> {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                applyArrival(player);
            }
        });
    }

    /** Tells {@code server} to expect {@code playerId} - the sending side of {@link #expectArrival}. */
    private void announceArrival(UUID playerId, ArrivalTarget target, String server) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("player", playerId.toString());
        switch (target) {
            case ArrivalTarget.ToPlayer toPlayer -> payload.put("to-player", toPlayer.playerId().toString());
            case ArrivalTarget.ToLocation location -> {
                payload.put("world", location.world());
                payload.put("x", Double.toString(location.x()));
                payload.put("y", Double.toString(location.y()));
                payload.put("z", Double.toString(location.z()));
            }
        }
        publish(ARRIVAL_TOPIC, payload, server);
    }

    private void onArrivalMessage(NetworkMessage message) {
        UUID playerId = UUID.fromString(message.get("player", ""));
        String toPlayer = message.get("to-player", null);
        ArrivalTarget target = toPlayer != null
                ? new ArrivalTarget.ToPlayer(UUID.fromString(toPlayer))
                : new ArrivalTarget.ToLocation(message.get("world", ""), Double.parseDouble(message.get("x", "0")),
                        Double.parseDouble(message.get("y", "0")), Double.parseDouble(message.get("z", "0")));
        expectArrival(playerId, target);
    }

    /** Called by {@link NetworkPresenceListener} - main thread. */
    void playerJoined(Player player) {
        present.put(player.getUniqueId(), row(player, networkNow()));
        // The arrival teleport needs the player fully in the world - next tick.
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> applyArrival(player), 5L);
        if (!enabled) {
            return;
        }
        report();
        if (!nameConfirmed && proxy.behindProxy()) {
            proxy.serverName(player).thenAccept(this::adoptProxyName).exceptionally(error -> null);
        }
    }

    /** Called by {@link NetworkPresenceListener} - main thread. */
    void playerLeft(Player player) {
        present.remove(player.getUniqueId());
        if (enabled) {
            report();
        }
    }

    private PlayerRow row(Player player, Instant joinedAt) {
        return new PlayerRow(player.getUniqueId(), player.getName(), serverName, joinedAt, locallyVanished.test(player.getUniqueId()));
    }

    /** By this server's clock, {@code null} if nobody knows. */
    private Instant joinedAt(Player player) {
        PlayerRow row = present.get(player.getUniqueId());
        return row == null ? null : row.joinedAt().minus(clockOffset);
    }

    /** What the proxy calls this server, as soon as a player is there to ask it through. */
    void adoptProxyName(String name) {
        if (nameConfirmed || name == null || name.isBlank()) {
            return;
        }
        nameConfirmed = true;
        scheduler.runAsync(() -> rememberedName.write(name));
        if (name.equals(serverName)) {
            nameKnown = true;
            return;
        }
        String previous = serverName;
        // Under its new name this server would take what it sent as '<previous>' for another server's messages.
        repository.latestMessageId().handle((id, error) -> error == null ? id : Long.MAX_VALUE).thenAccept(id -> scheduler.runOnMainThread(() -> {
            cursor.renamed(previous, id);
            serverName = name;
            nameKnown = true;
            inOrder(() -> repository.removeServer(previous));
            logger.info(() -> "Network mode: the proxy calls this server '" + name + "' - using that name "
                    + "(set network.server-name: " + name + " to skip the lookup).");
            heartbeat();
        }));
    }

    private void applyArrival(Player player) {
        Arrival arrival = arrivals.remove(player.getUniqueId());
        if (arrival == null || arrival.expiresAt().isBefore(Instant.now()) || !player.isOnline()) {
            return;
        }
        Location destination = switch (arrival.target()) {
            case ArrivalTarget.ToPlayer toPlayer -> {
                Player other = Bukkit.getPlayer(toPlayer.playerId());
                yield other == null ? null : other.getLocation();
            }
            case ArrivalTarget.ToLocation location -> {
                World world = Bukkit.getWorld(location.world());
                yield world == null ? null : new Location(world, location.x(), location.y(), location.z());
            }
        };
        if (destination != null) {
            player.eject();
            player.teleportAsync(destination);
        }
    }

    private void heartbeat() {
        Set<UUID> online = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            online.add(player.getUniqueId());
            present.compute(player.getUniqueId(), (id, known) -> row(player, known == null ? networkNow() : known.joinedAt()));
        }
        present.keySet().retainAll(online);
        report();
    }

    /**
     * Tells the others who is here - always everybody, never just who came or
     * went: only one report is written at a time, and if several wait for
     * that, the newest is all it takes. Main thread.
     */
    private void report() {
        List<PlayerRow> players = List.copyOf(present.values());
        // The count other servers show - vanished players are not in it.
        int visible = (int) players.stream().filter(player -> !player.vanished()).count();
        newest.set(new Report(new ServerRow(serverName, visible, Bukkit.getMaxPlayers(), currentTps(), version, startedAt, networkNow()), players));
        inOrder(() -> {
            Report report = newest.getAndSet(null);
            return report == null ? CompletableFuture.completedFuture(null)
                    : repository.heartbeat(report.server(), report.players()).whenComplete((ignored, error) -> reported(error));
        });
    }

    private void reported(Throwable error) {
        if (error == null) {
            heartbeatFailed.set(false);
        } else if (!DatabaseOutage.isLostConnection(error) && !heartbeatFailed.getAndSet(true)) {
            // Once, not every 5 seconds. That the database is gone is said for the whole plugin.
            logger.log(Level.WARNING, "Network mode: this server cannot write its heartbeat - the other servers "
                    + "see it as offline until it can.", error);
        } else {
            logger.log(Level.FINE, "Network mode: heartbeat failed", error);
        }
    }

    /**
     * Starts {@code write} when everything handed in before is written, or
     * has failed. Background work has no order of its own: that somebody left
     * could reach the database after they were back, and a heartbeat after
     * they had moved on.
     */
    private synchronized CompletableFuture<Void> inOrder(Supplier<CompletableFuture<Void>> write) {
        lastWrite = lastWrite.handle((ignored, error) -> null).thenCompose(ignored -> write.get());
        return lastWrite;
    }

    private void refresh() {
        readList().exceptionally(error -> {
            logger.log(Level.FINE, "Network mode: could not refresh the server list", error);
            return null;
        });
    }

    /** Reads every server and player into the snapshots. */
    private CompletableFuture<Void> readList() {
        long read = listReads.incrementAndGet();
        return repository.servers().thenCombine(repository.players(), (servers, players) -> snapshot(read, servers, players));
    }

    private synchronized Void snapshot(long read, List<ServerRow> serverRows, List<PlayerRow> playerRows) {
        if (read < shownRead) {
            return null;
        }
        shownRead = read;
        Duration offset = clockOffset;
        Instant now = networkNow();
        List<NetworkServer> servers = new ArrayList<>();
        Set<String> online = new java.util.HashSet<>();
        for (ServerRow row : serverRows) {
            if (row.lastSeen().isBefore(now.minus(SERVER_FORGET))) {
                continue;
            }
            boolean up = row.lastSeen().isAfter(now.minus(SERVER_TIMEOUT));
            if (up) {
                online.add(row.name());
            }
            servers.add(new NetworkServer(row.name(), true, up, up ? row.onlinePlayers() : 0, row.maxPlayers(), row.tps(),
                    row.version(), row.lastSeen().minus(offset)));
        }
        List<NetworkPlayer> players = playerRows.stream()
                .filter(row -> online.contains(row.server()))
                .map(row -> new NetworkPlayer(row.playerId(), row.name(), row.server(), row.joinedAt().minus(offset)))
                .toList();
        Set<UUID> vanished = playerRows.stream()
                .filter(row -> row.vanished() && online.contains(row.server()))
                .map(PlayerRow::playerId)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        serverSnapshot = List.copyOf(servers);
        playerSnapshot = players;
        vanishedSnapshot = vanished;
        return null;
    }

    private void refreshProxyList() {
        if (!listOtherServers.getAsBoolean()) {
            proxySnapshot = Map.of();
            return;
        }
        Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null || !proxy.behindProxy()) {
            return;
        }
        proxy.servers(carrier).thenCompose(names -> {
            Map<String, List<String>> result = new ConcurrentHashMap<>();
            List<CompletableFuture<Void>> lookups = new ArrayList<>();
            for (String name : names) {
                lookups.add(proxy.players(carrier, name).thenAccept(players -> result.put(name, players))
                        .exceptionally(error -> {
                            result.put(name, List.of());
                            return null;
                        }));
            }
            return CompletableFuture.allOf(lookups.toArray(CompletableFuture[]::new)).thenApply(ignored -> result);
        }).thenAccept(result -> proxySnapshot = Map.copyOf(result)).exceptionally(error -> null);
    }

    private void poll() {
        if (polling) {
            return;
        }
        polling = true;
        CompletableFuture<Void> read = cursor.started()
                ? repository.messagesSince(cursor.from(), serverName, POLL_LIMIT).thenAccept(rows -> {
                    List<MessageRow> fresh = cursor.accept(rows);
                    if (!fresh.isEmpty()) {
                        scheduler.runOnMainThread(() -> fresh.forEach(this::dispatch));
                    }
                })
                : repository.latestMessageId().thenAccept(cursor::start);
        read.whenComplete((ignored, error) -> {
            polling = false;
            if (error != null) {
                logger.log(Level.FINE, "Network mode: could not fetch messages", error);
            }
        });
    }

    private void dispatch(MessageRow row) {
        List<NetworkListener> subscribers = listeners.get(row.topic());
        if (subscribers == null || subscribers.isEmpty()) {
            return;
        }
        Map<String, String> payload;
        try {
            Map<String, String> parsed = gson.fromJson(row.payload(), PAYLOAD_TYPE);
            payload = parsed == null ? Map.of() : parsed;
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "Network mode: ignoring an unreadable '" + row.topic() + "' message from " + row.source(), e);
            return;
        }
        NetworkMessage message = new NetworkMessage(row.topic(), row.source(), payload, row.createdAt().minus(clockOffset));
        for (NetworkListener listener : subscribers) {
            try {
                listener.onMessage(message);
            } catch (RuntimeException e) {
                logger.log(Level.SEVERE, "Network mode: a listener for '" + row.topic() + "' failed", e);
            }
        }
    }

    private void prune() {
        readClock().thenCompose(ignored -> repository.pruneMessages(networkNow().minus(MESSAGE_LIFETIME)))
                .thenCompose(ignored -> {
                    long seen = cursor.newest();
                    return repository.latestMessageId().thenAccept(latest -> cursor.noticeReset(latest, seen));
                }).exceptionally(error -> null);
        arrivals.values().removeIf(arrival -> arrival.expiresAt().isBefore(Instant.now()));
    }

    private NetworkServer localServer() {
        int visible = (int) Bukkit.getOnlinePlayers().stream().filter(player -> !locallyVanished.test(player.getUniqueId())).count();
        return new NetworkServer(serverName, true, true, visible, Bukkit.getMaxPlayers(),
                currentTps(), version, Instant.now());
    }

    private List<NetworkPlayer> localPlayers() {
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        List<NetworkPlayer> players = new ArrayList<>(online.size());
        for (Player player : online) {
            players.add(new NetworkPlayer(player.getUniqueId(), player.getName(), serverName, joinedAt(player)));
        }
        players.sort(Comparator.comparing(NetworkPlayer::name, String.CASE_INSENSITIVE_ORDER));
        return players;
    }

    private static double currentTps() {
        double[] tps = Bukkit.getTPS();
        return tps.length == 0 ? 20.0 : Math.min(20.0, tps[0]);
    }
}
