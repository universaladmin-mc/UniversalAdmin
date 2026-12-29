package dev.universaladmin.modules.alerts;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.AlertChoices;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Who switched off what, for everybody and in memory: an alert reaches a
 * whole team at once, and must not ask the database first. What changes on
 * another server of the network is read again when that server says so, and
 * when somebody joins, should the message have been lost.
 */
public final class AlertChoiceStore implements AlertChoices {

    static final String NETWORK_TOPIC = "core:alerts";

    private final AlertChoiceRepository repository;
    private final NetworkService network;
    private final Logger logger;

    private final Map<UUID, Set<String>> off = new ConcurrentHashMap<>();
    /** One write after the other: of two clicks the second one counts. */
    private CompletableFuture<?> writes = CompletableFuture.completedFuture(null);
    /** Goes up with every change made here; what was read before it is outdated. */
    private long changes;
    private volatile boolean loaded;

    AlertChoiceStore(AlertChoiceRepository repository, NetworkService network, Logger logger) {
        this.repository = repository;
        this.network = network;
        this.logger = logger;
    }

    @Override
    public boolean switchedOff(UUID playerId, Key kind) {
        return off.getOrDefault(playerId, Set.of()).contains(kind.toString());
    }

    /** Everything, once at the start; called again until it worked. Until then everybody is told everything. */
    void load() {
        if (!loaded) {
            read(repository::findAll, all -> {
                off.clear();
                off.putAll(all);
                loaded = true;
            });
        }
    }

    void readAgain(UUID playerId) {
        read(() -> repository.findByPlayer(playerId), kinds -> put(playerId, kinds));
    }

    private <T> void read(Supplier<CompletableFuture<T>> query, Consumer<T> apply) {
        long before;
        synchronized (this) {
            before = changes;
        }
        query.get().whenComplete((found, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Could not read who switched off which alerts", error);
                return;
            }
            synchronized (this) {
                if (changes == before) {
                    apply.accept(found);
                    return;
                }
            }
            read(query, apply);
        });
    }

    /** Counts as soon as it is saved. */
    public synchronized CompletableFuture<Void> choose(UUID playerId, Key kind, boolean wanted) {
        changes++;
        CompletableFuture<Void> written = writes.handle((ignored, error) -> null)
                .thenCompose(ignored -> wanted ? repository.switchOn(playerId, kind.toString()) : repository.switchOff(playerId, kind.toString()))
                .thenRun(() -> {
                    remember(playerId, kind, wanted);
                    network.publish(NETWORK_TOPIC, Map.of("player", playerId.toString()));
                });
        writes = written;
        return written;
    }

    private synchronized void remember(UUID playerId, Key kind, boolean wanted) {
        changes++;
        Set<String> kinds = new HashSet<>(off.getOrDefault(playerId, Set.of()));
        if (wanted) {
            kinds.remove(kind.toString());
        } else {
            kinds.add(kind.toString());
        }
        put(playerId, kinds);
    }

    private void put(UUID playerId, Set<String> kinds) {
        if (kinds.isEmpty()) {
            off.remove(playerId);
        } else {
            off.put(playerId, Set.copyOf(kinds));
        }
    }

    void onNetworkChange(NetworkMessage message) {
        try {
            readAgain(UUID.fromString(message.get("player", "")));
        } catch (IllegalArgumentException e) {
            logger.warning("Ignored a message from " + message.source() + " about the alerts of nobody");
        }
    }
}
