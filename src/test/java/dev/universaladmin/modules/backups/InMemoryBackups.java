package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** {@link BackupRepository} and {@link RestoreOrderRepository} in memory, with the same guarantees. */
final class InMemoryBackups implements BackupRepository, RestoreOrderRepository {

    private record Row(BackupSummary summary, String fingerprint, StoredInventory stored) {
    }

    private final Map<Long, Row> rows = new HashMap<>();
    final Map<UUID, RestoreOrder> orders = new HashMap<>();
    private final Map<Long, Map<String, Handout>> handouts = new HashMap<>();
    /** Who is giving an order out right now. */
    private final Map<UUID, String> runningOn = new HashMap<>();
    private long nextId = 1;
    long largest = Long.MAX_VALUE;
    /** Nothing can be stored any more. */
    boolean broken;
    /** The server stops - or the database is gone - right after the player received a waiting restore. */
    boolean cannotFinish;

    List<BackupSummary> all() {
        return newestFirst(null, null);
    }

    private List<BackupSummary> newestFirst(UUID playerId, BackupCause cause) {
        List<BackupSummary> found = new ArrayList<>(rows.values().stream().map(Row::summary)
                .filter(summary -> playerId == null || summary.playerId().equals(playerId))
                .filter(summary -> cause == null || summary.cause() == cause).toList());
        found.sort(Comparator.comparingLong(BackupSummary::id).reversed());
        found.replaceAll(this::withHandouts);
        return found;
    }

    private BackupSummary withHandouts(BackupSummary of) {
        int times = handouts.getOrDefault(of.id(), Map.of()).values().stream().mapToInt(Handout::times).sum();
        return new BackupSummary(of.id(), of.playerId(), of.playerName(), of.cause(), of.createdAt(), of.place(), of.vitals(),
                of.counts(), of.death(), of.takenBy(), of.restores(), of.restoredAt(), of.restoredBy(), times);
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
        return CompletableFuture.completedFuture(Optional.ofNullable(rows.get(id)).map(Row::summary).map(this::withHandouts));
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
        if (row == null || row.summary().restores() != backup.restores()
                || withHandouts(row.summary()).handedOut() != backup.handedOut()) {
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
                of.counts(), of.death(), of.takenBy(), restores, at, by, 0);
    }

    @Override
    public CompletableFuture<Long> largest() {
        return CompletableFuture.completedFuture(largest);
    }

    @Override
    public CompletableFuture<List<Handout>> handouts(long id) {
        return CompletableFuture.completedFuture(List.copyOf(handouts.getOrDefault(id, Map.of()).values()));
    }

    @Override
    public CompletableFuture<Boolean> markHandedOut(BackupSummary backup, Handout next, Handout before) {
        Row row = rows.get(backup.id());
        Handout now = handouts.getOrDefault(backup.id(), Map.of()).get(slot(next));
        boolean asSeen = before == null ? now == null : now != null && now.times() == before.times();
        if (row == null || row.summary().restores() != backup.restores() || !asSeen) {
            return CompletableFuture.completedFuture(false);
        }
        handouts.computeIfAbsent(backup.id(), ignored -> new HashMap<>()).put(slot(next), next);
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public CompletableFuture<Void> unmarkHandedOut(BackupSummary backup, Handout next, Handout before) {
        if (before == null) {
            handouts.get(backup.id()).remove(slot(next), next);
        } else {
            handouts.get(backup.id()).replace(slot(next), next, before);
        }
        return CompletableFuture.completedFuture(null);
    }

    private static String slot(Handout handout) {
        return (handout.enderChest() ? "e" : "i") + handout.slot();
    }

    @Override
    public CompletableFuture<Void> delete(long id) {
        rows.remove(id);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Integer> prune(UUID playerId, BackupCause cause, int keep, long mostBytes) {
        int before = rows.size();
        newestFirst(playerId, cause).stream().skip(keep).forEach(summary -> rows.remove(summary.id()));
        long bytes = 0;
        for (BackupSummary summary : newestFirst(playerId, null)) {
            boolean newest = bytes == 0;
            bytes += rows.get(summary.id()).stored().size();
            if (mostBytes > 0 && bytes > mostBytes && !newest) {
                rows.remove(summary.id());
            }
        }
        return CompletableFuture.completedFuture(before - rows.size());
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
    public CompletableFuture<Boolean> claim(RestoreOrder order, String server) {
        boolean mine = order.equals(orders.get(order.playerId())) && runningOn.getOrDefault(order.playerId(), server).equals(server);
        if (mine) {
            runningOn.put(order.playerId(), server);
        }
        return CompletableFuture.completedFuture(mine);
    }

    @Override
    public CompletableFuture<Void> release(RestoreOrder order, String server) {
        runningOn.remove(order.playerId(), server);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> releaseAll(String server) {
        runningOn.values().removeIf(server::equals);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> remove(RestoreOrder order, Set<String> others) {
        if (others.contains(runningOn.getOrDefault(order.playerId(), ""))) {
            return CompletableFuture.completedFuture(false);
        }
        runningOn.remove(order.playerId());
        return CompletableFuture.completedFuture(orders.remove(order.playerId(), order));
    }

    @Override
    public CompletableFuture<Boolean> finish(RestoreOrder order, Instant at) {
        if (cannotFinish) {
            return CompletableFuture.failedFuture(new IllegalStateException("database is gone"));
        }
        runningOn.remove(order.playerId());
        boolean mine = orders.remove(order.playerId(), order);
        Row row = rows.get(order.backupId());
        if (mine && row != null) {
            put(row, row.summary().restores() + 1, at, order.requestedBy());
        }
        return CompletableFuture.completedFuture(mine);
    }
}
