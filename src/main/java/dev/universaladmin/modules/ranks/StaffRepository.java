package dev.universaladmin.modules.ranks;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** {@code ua_staff_ranks} - see {@link RanksMigration}. */
public interface StaffRepository {

    CompletableFuture<List<StaffRecord>> findAll();

    /** What every server knows about {@code playerId}. */
    CompletableFuture<List<StaffRecord>> findByPlayer(UUID playerId);

    /** Adds {@code entry} or replaces the one of the same player and server. */
    CompletableFuture<Void> save(StaffRecord entry);

    CompletableFuture<Void> delete(UUID playerId, String server);

    /** Deletes what every server but {@code server} knows about {@code playerId}. */
    CompletableFuture<Void> deleteOthers(UUID playerId, String server);

    /** Deletes what every server knows about {@code playerId}. */
    CompletableFuture<Void> deleteAll(UUID playerId);
}
