package dev.universaladmin.modules.server;

import dev.universaladmin.action.Actor;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.ScopeKeys;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Maintenance per scope key: {@code local} without network mode,
 * {@code server:<name>} for this server in network mode and {@code network}
 * for the whole network. A network server without a row of its own yet
 * (first start after the upgrade from the single shared row) reads
 * {@code local}, the copied old row, until it saves its own.
 *
 * <p>The network's state changes on another server arrive as a
 * {@link #NETWORK_TOPIC} message (and, as a fallback, with
 * {@link #refresh()}, which the module runs every few seconds in network
 * mode). An unnamed server is called {@code server-<port>} until the proxy
 * tells its real name after the first join; {@link #refresh()} then loads
 * the state for the new name and removes players that state refuses.
 */
public final class DefaultMaintenanceService implements MaintenanceService, NetworkListener {

    /** Network channel topic: the network's maintenance changed - reload it, and with {@code kick=true} remove refused players. */
    public static final String NETWORK_TOPIC = "server.maintenance";
    static final String LOCAL_SCOPE = ScopeKeys.LOCAL;
    static final String NETWORK_SCOPE = ScopeKeys.NETWORK;

    /** What refused players read while nobody has set a message. */
    static final MessageKey AT_THE_DOOR = MessageKey.of("server.maintenance.at-the-door");
    /** The length of the database column. */
    private static final int MAX_REASON = 255;

    private final MaintenanceStateRepository repository;
    private final SettingsService settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final Logger logger;
    private final NetworkService network;
    /** Bumped before and after every save, so a refresh that overlapped one does not overwrite the saved state with an older read. */
    private final AtomicLong writes = new AtomicLong();
    /** The change before the next one; guarded by {@code this}. */
    private CompletableFuture<?> changing = CompletableFuture.completedFuture(null);

    private volatile MaintenanceState server;
    private volatile MaintenanceState networkWide = MaintenanceState.disabled();
    private volatile String loadedServerKey;

    public DefaultMaintenanceService(
            MaintenanceStateRepository repository, SettingsService settings, MessageService messages, TaskScheduler scheduler,
            Logger logger, NetworkService network) {
        this.repository = repository;
        this.settings = settings;
        this.messages = messages;
        this.scheduler = scheduler;
        this.logger = logger;
        this.network = network;
        // Seeds synchronously from config.yml's defaults so current()/blockedBy()
        // are correct even in the brief window before the async DB load below
        // completes - see the class javadoc. Without a message of its own:
        // the configured one is looked up when it is needed, and must not be
        // saved as this server's own with the first change.
        this.server = new MaintenanceState(
                settings.get(CoreSettings.MAINTENANCE_ENABLED), null, null, Set.of(), Instant.now(), "startup-default");
        refresh().exceptionally(error -> {
            logger.log(Level.WARNING, "Failed to load persisted maintenance state; keeping the config.yml default.", error);
            return null;
        });
    }

    /** Reloads both scopes from storage (asynchronously); the cache keeps its values if the load fails. */
    public CompletableFuture<Void> refresh() {
        String key = serverKey();
        boolean networkMode = network.enabled();
        long generation = writes.get();
        Set<String> keys = networkMode ? Set.of(key, NETWORK_SCOPE, LOCAL_SCOPE) : Set.of(LOCAL_SCOPE);
        return repository.load(keys).thenAccept(rows -> {
            if (writes.get() != generation) {
                return;
            }
            String previousKey = loadedServerKey;
            MaintenanceState own = rows.containsKey(key) ? rows.get(key) : rows.get(LOCAL_SCOPE);
            if (own != null) {
                server = own;
            }
            if (networkMode) {
                networkWide = rows.getOrDefault(NETWORK_SCOPE, MaintenanceState.disabled());
            }
            loadedServerKey = key;
            if (previousKey != null && !previousKey.equals(key) && server.enabled()) {
                // Players joined under the name this server had before the proxy told the real one.
                kickBlocked();
            }
        });
    }

    @Override
    public void onMessage(NetworkMessage message) {
        boolean kick = Boolean.parseBoolean(message.get("kick", "false"));
        refresh().thenRun(() -> {
            if (kick) {
                kickBlocked();
            }
        }).exceptionally(error -> {
            logger.log(Level.WARNING, "Failed to reload the network maintenance state after a change on " + message.source(), error);
            return null;
        });
    }

    @Override
    public MaintenanceState current(MaintenanceScope scope) {
        if (scope == MaintenanceScope.NETWORK) {
            return network.enabled() ? networkWide : MaintenanceState.disabled();
        }
        return server;
    }

    @Override
    public boolean networkAvailable() {
        return network.enabled();
    }

    @Override
    public boolean active() {
        return server.enabled() || current(MaintenanceScope.NETWORK).enabled();
    }

    @Override
    public CompletableFuture<Optional<MaintenanceState>> enable(
            MaintenanceScope scope, MaintenanceState shown, String reason, String message, boolean kickNonBypass, Actor actor) {
        return change(scope, kickNonBypass, before -> isOutdated(shown, before) ? null : new MaintenanceState(
                true, shortened(givenOr(reason, before.reason())), givenOr(message, before.message()),
                before.allowedPlayers(), after(before), actor.displayName())).thenApply(saved -> {
                    if (kickNonBypass && saved.isPresent()) {
                        kickBlocked();
                    }
                    return saved;
                });
    }

    private static boolean isOutdated(MaintenanceState shown, MaintenanceState now) {
        return shown != null && !now.isStillAsIn(shown);
    }

    /** Never the same moment twice: it is how a change by somebody else is noticed. */
    private static Instant after(MaintenanceState before) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        return now.isAfter(before.updatedAt()) ? now : before.updatedAt().plusMillis(1);
    }

    /** {@code null} is "not said" and keeps what was stored, blank clears it. */
    private static String givenOr(String given, String stored) {
        if (given == null) {
            return stored;
        }
        String text = given.strip();
        return text.isEmpty() ? null : text;
    }

    /** A reason from the console can be longer than its column - MySQL would refuse to save it, and maintenance would stay off. */
    private static String shortened(String reason) {
        return reason != null && reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON) : reason;
    }

    @Override
    public CompletableFuture<Optional<MaintenanceState>> disable(MaintenanceScope scope, MaintenanceState shown, Actor actor) {
        return change(scope, false, before -> isOutdated(shown, before) ? null : new MaintenanceState(
                false, before.reason(), before.message(), before.allowedPlayers(), after(before), actor.displayName()));
    }

    @Override
    public CompletableFuture<MaintenanceState> setAllowedPlayers(
            MaintenanceScope scope, Set<String> shown, Set<String> wanted, Actor actor) {
        return change(scope, false, before -> new MaintenanceState(before.enabled(), before.reason(), before.message(),
                before.allowedAfterEdit(shown, wanted), after(before), actor.displayName())).thenApply(Optional::orElseThrow);
    }

    @Override
    public Optional<MaintenanceScope> blockedBy(Player player) {
        MaintenanceState networkNow = current(MaintenanceScope.NETWORK);
        MaintenanceState serverNow = server;
        if (!networkNow.enabled() && !serverNow.enabled()) {
            return Optional.empty();
        }
        if (player.hasPermission(ServerPermissions.BYPASS_MAINTENANCE.value())) {
            return Optional.empty();
        }
        if (networkNow.enabled() && !networkNow.isAllowedByName(PlayerNames.real(player))) {
            return Optional.of(MaintenanceScope.NETWORK);
        }
        if (serverNow.enabled() && !serverNow.isAllowedByName(PlayerNames.real(player))) {
            return Optional.of(MaintenanceScope.SERVER);
        }
        return Optional.empty();
    }

    @Override
    public String kickMessage(MaintenanceScope scope) {
        String message = current(scope).message();
        if (message != null && !message.isBlank()) {
            return message;
        }
        String configured = settings.get(CoreSettings.MAINTENANCE_KICK_MESSAGE);
        return configured.isBlank() || configured.equals(CoreSettings.MAINTENANCE_KICK_MESSAGE_AS_SHIPPED)
                ? messages.get(AT_THE_DOOR) : configured;
    }

    /**
     * One after the other, and each to what is stored by then: two at the same moment, here or on two servers, would
     * otherwise both start from the same old state, and the later one would take back what the first one did.
     *
     * @param change see {@link MaintenanceStateRepository#change}
     */
    private synchronized CompletableFuture<Optional<MaintenanceState>> change(
            MaintenanceScope scope, boolean kick, UnaryOperator<MaintenanceState> change) {
        if (scope == MaintenanceScope.NETWORK && !network.enabled()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Network maintenance needs network mode"));
        }
        CompletableFuture<Optional<MaintenanceState>> result = changing.handle((done, error) -> null).thenCompose(ignored -> {
            writes.incrementAndGet();
            // A server without a row of its own yet goes on with what it has read elsewhere.
            MaintenanceState known = current(scope);
            return repository.change(key(scope), stored -> change.apply(stored == null ? known : stored));
        }).thenCompose(saved -> {
            if (saved.isEmpty()) {
                // Somebody else was faster, and what they did may not be known here yet.
                return refresh().thenApply(ignored -> saved);
            }
            if (scope == MaintenanceScope.NETWORK) {
                networkWide = saved.get();
                network.publish(NETWORK_TOPIC, Map.of("kick", Boolean.toString(kick)));
            } else {
                server = saved.get();
            }
            writes.incrementAndGet();
            return CompletableFuture.completedFuture(saved);
        });
        changing = result;
        return result;
    }

    private String serverKey() {
        return ScopeKeys.server(network);
    }

    private String key(MaintenanceScope scope) {
        return scope == MaintenanceScope.NETWORK ? NETWORK_SCOPE : serverKey();
    }

    /** Removes every online player maintenance refuses: from the network for its maintenance, to the fallback server for this server's. */
    private void kickBlocked() {
        scheduler.runOnMainThread(() -> {
            for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
                blockedBy(player).ifPresent(scope -> {
                    Component reason = ComponentMessages.renderScreen(LocaleScope.call(messages.localeOf(player), () -> kickMessage(scope)));
                    if (scope == MaintenanceScope.NETWORK) {
                        network.disconnect(player, reason);
                    } else {
                        player.kick(reason);
                    }
                });
            }
        });
    }
}
