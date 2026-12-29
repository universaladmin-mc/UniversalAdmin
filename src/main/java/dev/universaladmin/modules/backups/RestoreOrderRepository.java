package dev.universaladmin.modules.backups;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Stored {@link RestoreOrder}s - see {@code JdbcRestoreOrderRepository}. */
public interface RestoreOrderRepository {

    /** {@code false} if one is waiting for this player already. */
    CompletableFuture<Boolean> add(RestoreOrder order);

    CompletableFuture<Optional<RestoreOrder>> find(UUID playerId);

    /**
     * Removes exactly this order. {@code true} for the one caller who did -
     * whoever wants to carry it out has to win this first, so it never
     * happens twice.
     */
    CompletableFuture<Boolean> remove(RestoreOrder order);
}
