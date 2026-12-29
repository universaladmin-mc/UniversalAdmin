package dev.universaladmin.modules.ranks;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** One server of the tests: who is online on it with which standing, and who is an operator. */
final class FakeServer implements ServerStaff {

    /** Everything at once, on the calling thread. */
    static final TaskScheduler DIRECT = new TaskScheduler() {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            try {
                return CompletableFuture.completedFuture(task.get());
            } catch (RuntimeException e) {
                return CompletableFuture.failedFuture(e);
            }
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            return supplyAsync(() -> {
                task.run();
                return null;
            });
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    };

    final Map<UUID, Standing> online = new HashMap<>();
    final Map<UUID, String> operators = new HashMap<>();
    final NetworkService network = mock(NetworkService.class, RETURNS_DEEP_STUBS);

    /** @param name in a network, {@code null} for a server on its own */
    FakeServer(String name) {
        when(network.enabled()).thenReturn(name != null);
        when(network.serverName()).thenReturn(name);
        when(network.player(anyString())).thenReturn(Optional.empty());
    }

    @Override
    public Optional<Standing> online(UUID playerId) {
        return Optional.ofNullable(online.get(playerId));
    }

    /** Who has {@code *}, whatever rank they have besides. */
    final Set<UUID> everything = new HashSet<>();

    @Override
    public Optional<Standing> power(UUID playerId) {
        return operator(playerId) ? Optional.of(Standing.OPERATOR)
                : everything.contains(playerId) ? Optional.of(Standing.ALL_PERMISSIONS) : Optional.empty();
    }

    @Override
    public boolean operator(UUID playerId) {
        return operators.containsKey(playerId);
    }

    @Override
    public Map<UUID, String> operators() {
        return operators;
    }
}
