package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Stored backups - see {@code JdbcBackupRepository}. Newest first everywhere.
 * Not a {@link dev.universaladmin.storage.Repository}: that one loads whole
 * rows, and the items (often most of the database) are only ever loaded for
 * the one backup somebody looks at.
 */
public interface BackupRepository {

    /** The newest backup of a player and what {@link InventoryPacker.Packed#fingerprint()} it had. */
    record Newest(BackupSummary summary, String fingerprint) {
    }

    /** @return {@code summary} with its new id */
    CompletableFuture<BackupSummary> insert(BackupSummary summary, String fingerprint, StoredInventory stored);

    /** @param playerId {@code null} for every player; {@code cause} {@code null} for every cause */
    CompletableFuture<List<BackupSummary>> find(UUID playerId, BackupCause cause, int limit);

    CompletableFuture<Optional<BackupSummary>> findById(long id);

    CompletableFuture<Optional<Newest>> newest(UUID playerId);

    CompletableFuture<Optional<StoredInventory>> loadItems(long id);

    /**
     * Counts one more restore - but only if {@code backup} still has the
     * {@link BackupSummary#restores()} it was read with. {@code false} means
     * somebody else restored it meanwhile, on this or another server.
     */
    CompletableFuture<Boolean> markRestored(BackupSummary backup, String by, Instant at);

    /** Takes {@link #markRestored} back: {@code backup} is what it was before. */
    CompletableFuture<Void> unmarkRestored(BackupSummary backup);

    /**
     * Deletes all but the newest {@code keep} backups of one player and
     * cause. Like {@link #deleteOlderThan}, spares one that waits to be restored.
     */
    CompletableFuture<Integer> prune(UUID playerId, BackupCause cause, int keep);

    CompletableFuture<Integer> deleteOlderThan(Instant limit);
}
