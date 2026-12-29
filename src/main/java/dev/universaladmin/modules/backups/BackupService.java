package dev.universaladmin.modules.backups;

import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stores and finds backups. The caller copies the items on the main thread
 * ({@link InventoryCapture}); reading, comparing, compressing and writing
 * them happens in the background. Whether a moment is worth storing decides
 * {@link BackupRules}.
 */
public final class BackupService {

    /** What became of a capture. {@code backup} is the new one, or for {@code UNCHANGED} the one that already holds the same. */
    public record Saved(BackupRules.Decision decision, BackupSummary backup) {
    }

    /** A backup with its items. */
    public record Loaded(BackupSummary summary, BackupContents contents) {
    }

    /** What a MySQL {@code MEDIUMBLOB} holds, with some room for the rest of the statement. */
    static final long MAX_BYTES = 15L * 1024 * 1024;

    private final BackupRepository repository;
    private final InventoryPacker packer;
    private final ToIntFunction<BackupCause> keep;
    private final TaskScheduler scheduler;
    private final Logger logger;
    /** The last save under way per player: the next one waits for it, so it compares with what that one stored. */
    private final Map<UUID, CompletableFuture<Void>> saving = new ConcurrentHashMap<>();

    public BackupService(BackupRepository repository, InventoryPacker packer, ToIntFunction<BackupCause> keep,
            TaskScheduler scheduler, Logger logger) {
        this.repository = repository;
        this.packer = packer;
        this.keep = keep;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    /** Whether backups of this kind are taken at all - to not even copy the items otherwise. */
    public boolean wanted(BackupCause cause) {
        return keep.applyAsInt(cause) > 0;
    }

    /** Stores {@code capture} if it is worth it. A failure is logged here; the future still fails. */
    public CompletableFuture<Saved> save(InventoryCapture capture) {
        int limit = keep.applyAsInt(capture.cause());
        if (limit <= 0) {
            return CompletableFuture.completedFuture(new Saved(BackupRules.Decision.OFF, null));
        }
        return inOrder(capture.playerId(), () -> scheduler.supplyAsync(() -> packer.pack(capture))
                .thenCompose(packed -> repository.newest(capture.playerId())
                        .thenCompose(newest -> store(capture, packed, newest.orElse(null), limit))))
                .whenComplete((saved, error) -> {
                    if (error != null) {
                        logger.log(Level.SEVERE, "The inventory backup of " + capture.playerName() + " ("
                                + capture.cause().key() + ") could not be stored", error);
                    }
                });
    }

    private CompletableFuture<Saved> store(InventoryCapture capture, InventoryPacker.Packed packed, BackupRepository.Newest newest, int limit) {
        BackupRules.Decision decision = BackupRules.decide(capture.cause(), limit, packed, capture.vitals().level(), newest);
        if (decision != BackupRules.Decision.STORE) {
            return CompletableFuture.completedFuture(
                    new Saved(decision, decision == BackupRules.Decision.UNCHANGED ? newest.summary() : null));
        }
        if (packed.stored().size() > MAX_BYTES) {
            return CompletableFuture.failedFuture(new IllegalStateException("the items take " + packed.stored().size() / 1024 / 1024
                    + " MB, more than a backup can hold (" + MAX_BYTES / 1024 / 1024 + " MB)"));
        }
        BackupSummary summary = new BackupSummary(0, capture.playerId(), capture.playerName(), capture.cause(), capture.takenAt(),
                capture.place(), capture.vitals(), packed.counts(), capture.death(), capture.takenBy(), 0, null, null);
        return repository.insert(summary, packed.fingerprint(), packed.stored()).thenCompose(stored ->
                repository.prune(capture.playerId(), capture.cause(), limit).handle((removed, error) -> {
                    if (error != null) {
                        // The backup itself is safe; the next one cleans up.
                        logger.log(Level.WARNING, "Could not clean up older inventory backups of " + capture.playerName(), error);
                    }
                    return new Saved(BackupRules.Decision.STORE, stored);
                }));
    }

    public CompletableFuture<List<BackupSummary>> of(UUID playerId, BackupCause cause, int limit) {
        return repository.find(playerId, cause, limit);
    }

    /** The newest backups of every player. */
    public CompletableFuture<List<BackupSummary>> recent(BackupCause cause, int limit) {
        return repository.find(null, cause, limit);
    }

    /** @param cause {@code null} for the newest of any cause */
    public CompletableFuture<Optional<BackupSummary>> newest(UUID playerId, BackupCause cause) {
        return repository.find(playerId, cause, 1).thenApply(found -> found.stream().findFirst());
    }

    public CompletableFuture<Optional<BackupSummary>> find(long id) {
        return repository.findById(id);
    }

    public CompletableFuture<Optional<Loaded>> load(long id) {
        return repository.findById(id).thenCompose(summary -> {
            if (summary.isEmpty()) {
                return CompletableFuture.completedFuture(Optional.<Loaded>empty());
            }
            return repository.loadItems(id).thenCompose(items -> scheduler.supplyAsync(
                    () -> items.map(stored -> new Loaded(summary.get(), packer.unpack(stored, id)))));
        });
    }

    CompletableFuture<Boolean> markRestored(BackupSummary backup, String by) {
        return repository.markRestored(backup, by, Instant.now());
    }

    CompletableFuture<Void> unmarkRestored(BackupSummary backup) {
        return repository.unmarkRestored(backup);
    }

    /** Deletes backups older than {@code days}; 0 keeps them. */
    public CompletableFuture<Integer> deleteOlderThan(int days) {
        return days <= 0 ? CompletableFuture.completedFuture(0)
                : repository.deleteOlderThan(Instant.now().minus(Duration.ofDays(days)));
    }

    /** Waits until every save under way is done, at most {@code timeout} - when the server stops. */
    public void finish(Duration timeout) {
        CompletableFuture<?>[] open = saving.values().toArray(CompletableFuture[]::new);
        try {
            CompletableFuture.allOf(open).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            logger.log(Level.WARNING, "Not every inventory backup was stored within " + timeout.toSeconds() + " seconds", e);
        }
    }

    private <T> CompletableFuture<T> inOrder(UUID playerId, Supplier<CompletableFuture<T>> work) {
        CompletableFuture<Void> mine = new CompletableFuture<>();
        CompletableFuture<Void> before = saving.put(playerId, mine);
        CompletableFuture<T> result = (before == null ? CompletableFuture.<Void>completedFuture(null) : before)
                .thenCompose(ignored -> work.get());
        return result.whenComplete((value, error) -> {
            saving.remove(playerId, mine);
            mine.complete(null);
        });
    }
}
