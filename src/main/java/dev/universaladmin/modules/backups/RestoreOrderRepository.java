package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Stored {@link RestoreOrder}s - see {@code JdbcRestoreOrderRepository}. */
public interface RestoreOrderRepository {

    /** {@code false} if one is waiting for this player already. */
    CompletableFuture<Boolean> add(RestoreOrder order);

    CompletableFuture<Optional<RestoreOrder>> find(UUID playerId);

    /**
     * Notes that {@code server} is giving {@code order} out now - from then
     * on nobody can cancel it any more. {@code false} if it was cancelled
     * already, or another server is at it. A server that was stopped in the
     * middle gets it again: it knows from the player's data whether they
     * received it (see {@link PlayerInventories#received}).
     */
    CompletableFuture<Boolean> claim(RestoreOrder order, String server);

    /** Takes {@link #claim} back: it did not work out, the order waits again. */
    CompletableFuture<Void> release(RestoreOrder order, String server);

    /** Every order {@code server} was at when it stopped waits again. */
    CompletableFuture<Void> releaseAll(String server);

    /**
     * Cancels exactly this order. {@code true} for the one caller who did,
     * {@code false} if it is gone - or one of {@code others}, the other
     * servers that are up, is giving it out right now.
     */
    CompletableFuture<Boolean> remove(RestoreOrder order, Set<String> others);

    /**
     * The player has received {@code order}: removes it and counts the
     * restore on its backup, both or neither. {@code false} if it was gone.
     */
    CompletableFuture<Boolean> finish(RestoreOrder order, Instant at);
}
