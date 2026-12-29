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

    /** The most a single backup can take ({@link StoredInventory#size()}); asked of the database once. */
    CompletableFuture<Long> largest();

    /**
     * Counts one more restore - but only if {@code backup} still has the
     * {@link BackupSummary#restores()} and {@link BackupSummary#handedOut()}
     * it was read with. {@code false} means somebody else gave something of
     * it back meanwhile, on this or another server.
     */
    CompletableFuture<Boolean> markRestored(BackupSummary backup, String by, Instant at);

    /** Takes {@link #markRestored} back: {@code backup} is what it was before. */
    CompletableFuture<Void> unmarkRestored(BackupSummary backup);

    /** The items that were given out of a backup on their own. */
    CompletableFuture<List<Handout>> handouts(long id);

    /**
     * Notes that one item of {@code backup} is given out - but only if it was
     * given out exactly {@code before} times ({@code null}: never) until now,
     * and the backup has not been restored since it was read. {@code false}
     * means somebody else was faster.
     */
    CompletableFuture<Boolean> markHandedOut(BackupSummary backup, Handout next, Handout before);

    /** Takes {@link #markHandedOut} back. */
    CompletableFuture<Void> unmarkHandedOut(BackupSummary backup, Handout next, Handout before);

    /**
     * Deletes all but the newest {@code keep} backups of one player and
     * cause, then the player's oldest ones of any cause until what is left
     * takes at most {@code mostBytes} (0: no limit). The newest one stays,
     * and like {@link #deleteOlderThan} it spares one that waits to be restored.
     */
    CompletableFuture<Integer> prune(UUID playerId, BackupCause cause, int keep, long mostBytes);

    /** Deletes one backup, unless it waits to be restored. */
    CompletableFuture<Void> delete(long id);

    /** Works in small steps with a pause between them: others need the database, too. */
    CompletableFuture<Integer> deleteOlderThan(Instant limit);
}
