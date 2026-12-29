package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** {@link BackupRepository} and {@link RestoreOrderRepository} in memory, with the same guarantees. */
final class InMemoryBackups implements BackupRepository, RestoreOrderRepository {

    private record Row(BackupSummary summary, String fingerprint, StoredInventory stored) {
    }

    private final Map<Long, Row> rows = new HashMap<>();
    final Map<UUID, RestoreOrder> orders = new HashMap<>();
    private long nextId = 1;
    boolean broken;

    List<BackupSummary> all() {
        return newestFirst(null, null);
    }

    private List<BackupSummary> newestFirst(UUID playerId, BackupCause cause) {
        List<BackupSummary> found = new ArrayList<>(rows.values().stream().map(Row::summary)
                .filter(summary -> playerId == null || summary.playerId().equals(playerId))
                .filter(summary -> cause == null || summary.cause() == cause).toList());
        found.sort(Comparator.comparingLong(BackupSummary::id).reversed());
        return found;
    }

    @Override
    public CompletableFuture<BackupSummary> insert(BackupSummary summary, String fingerprint, StoredInventory stored) {
        if (broken) {
            return CompletableFuture.failedFuture(new IllegalStateException("database is gone"));
        }
        BackupSummary saved = copy(summary, nextId++, summary.restores(), summary.restoredAt(), summary.restoredBy());
        rows.put(saved.id(), new Row(saved, fingerprint, stored));
        return CompletableFuture.completedFuture(saved);
    }

    @Override
    public CompletableFuture<List<BackupSummary>> find(UUID playerId, BackupCause cause, int limit) {
        return CompletableFuture.completedFuture(newestFirst(playerId, cause).stream().limit(limit).toList());
    }

    @Override
    public CompletableFuture<Optional<BackupSummary>> findById(long id) {
        return CompletableFuture.completedFuture(Optional.ofNullable(rows.get(id)).map(Row::summary));
    }

    @Override
    public CompletableFuture<Optional<Newest>> newest(UUID playerId) {
        return CompletableFuture.completedFuture(newestFirst(playerId, null).stream().findFirst()
                .map(summary -> new Newest(summary, rows.get(summary.id()).fingerprint())));
    }

    @Override
    public CompletableFuture<Optional<StoredInventory>> loadItems(long id) {
        return CompletableFuture.completedFuture(Optional.ofNullable(rows.get(id)).map(Row::stored));
    }

    @Override
    public CompletableFuture<Boolean> markRestored(BackupSummary backup, String by, Instant at) {
        Row row = rows.get(backup.id());
        if (row == null || row.summary().restores() != backup.restores()) {
            return CompletableFuture.completedFuture(false);
        }
        put(row, backup.restores() + 1, at, by);
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public CompletableFuture<Void> unmarkRestored(BackupSummary backup) {
        Row row = rows.get(backup.id());
        if (row.summary().restores() == backup.restores() + 1) {
            put(row, backup.restores(), backup.restoredAt(), backup.restoredBy());
        }
        return CompletableFuture.completedFuture(null);
    }

    private void put(Row row, int restores, Instant at, String by) {
        BackupSummary old = row.summary();
        rows.put(old.id(), new Row(copy(old, old.id(), restores, at, by), row.fingerprint(), row.stored()));
    }

    private static BackupSummary copy(BackupSummary of, long id, int restores, Instant at, String by) {
        return new BackupSummary(id, of.playerId(), of.playerName(), of.cause(), of.createdAt(), of.place(), of.vitals(),
                of.counts(), of.death(), of.takenBy(), restores, at, by);
    }

    void delete(long id) {
        rows.remove(id);
    }

    @Override
    public CompletableFuture<Integer> prune(UUID playerId, BackupCause cause, int keep) {
        List<BackupSummary> surplus = newestFirst(playerId, cause).stream().skip(keep).toList();
        surplus.forEach(summary -> rows.remove(summary.id()));
        return CompletableFuture.completedFuture(surplus.size());
    }

    @Override
    public CompletableFuture<Integer> deleteOlderThan(Instant limit) {
        int before = rows.size();
        rows.values().removeIf(row -> row.summary().createdAt().isBefore(limit));
        return CompletableFuture.completedFuture(before - rows.size());
    }

    @Override
    public CompletableFuture<Boolean> add(RestoreOrder order) {
        return CompletableFuture.completedFuture(orders.putIfAbsent(order.playerId(), order) == null);
    }

    @Override
    public CompletableFuture<Optional<RestoreOrder>> find(UUID playerId) {
        return CompletableFuture.completedFuture(Optional.ofNullable(orders.get(playerId)));
    }

    @Override
    public CompletableFuture<Boolean> remove(RestoreOrder order) {
        return CompletableFuture.completedFuture(orders.remove(order.playerId(), order));
    }
}
