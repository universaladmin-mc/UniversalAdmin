package dev.universaladmin.modules.server;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

/**
 * Persists one {@link MaintenanceState} per scope key: {@code local} (a
 * server without network mode), {@code server:<name>} (one server of a
 * network) and {@code network} (the whole network) - see
 * {@link DefaultMaintenanceService}. Deliberately not a
 * {@link dev.universaladmin.storage.Repository}: a handful of fixed keys,
 * always read together, never queried.
 */
public interface MaintenanceStateRepository {

    /** The stored states for {@code scopes}; a scope without a row is absent from the map. */
    CompletableFuture<Map<String, MaintenanceState>> load(Set<String> scopes);

    /**
     * Changes what is stored for {@code scope}. In a network every server may do that at any time, so {@code change} is
     * made to what is there and asked again if another server was faster: it must do nothing but answer.
     *
     * @param change gets the stored state, or {@code null} without a row, and returns the new one, with a later
     *               {@link MaintenanceState#updatedAt} - or {@code null} to leave it as it is
     * @return what is stored now, or empty if {@code change} left it
     */
    CompletableFuture<Optional<MaintenanceState>> change(String scope, UnaryOperator<MaintenanceState> change);
}
