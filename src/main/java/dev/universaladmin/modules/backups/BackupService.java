package dev.universaladmin.modules.backups;

import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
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

        /** For somebody who knows the player by another name than the recorded one. */
        public Loaded calling(String name) {
            return new Loaded(summary.calling(name), contents);
        }
    }

    /** How many backups of one player are looked at to find the newest one. */
    private static final int MOST_SHOWN = 500;

    private final BackupRepository repository;
    private final InventoryPacker packer;
    private final ToIntFunction<BackupCause> keep;
    private final LongSupplier bytesPerPlayer;
    private final TaskScheduler scheduler;
    private final Logger logger;
    /** The last save under way per player: the next one waits for it, so it compares with what that one stored. */
    private final Map<UUID, CompletableFuture<Void>> saving = new ConcurrentHashMap<>();
    /** Backups of {@link #saveBefore} whose restore has not happened yet. */
    private final Set<Long> provisional = ConcurrentHashMap.newKeySet();

    /** @param bytesPerPlayer what all backups of one player may take together, 0 for no limit */
    public BackupService(BackupRepository repository, InventoryPacker packer, ToIntFunction<BackupCause> keep,
            LongSupplier bytesPerPlayer, TaskScheduler scheduler, Logger logger) {
        this.repository = repository;
        this.packer = packer;
        this.keep = keep;
        this.bytesPerPlayer = bytesPerPlayer;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    /** Whether backups of this kind are taken at all - to not even copy the items otherwise. */
    public boolean wanted(BackupCause cause) {
        return keep.applyAsInt(cause) > 0;
    }

    /** Stores {@code capture} if it is worth it. A failure is logged here; the future still fails. */
    public CompletableFuture<Saved> save(InventoryCapture capture) {
        return save(capture, false).whenComplete((saved, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "The inventory backup of " + capture.playerName() + " ("
                        + capture.cause().key() + ") could not be stored", error);
            }
        });
    }

    /**
     * Stores what a player carries right before a restore replaces it. Until
     * {@link #confirm} it deletes no older backup: a restore that does not
     * work out must not cost one that did.
     *
     * @param superseded what an earlier attempt of the same restore stored, or {@code null} - this one takes its place
     */
    CompletableFuture<Saved> saveBefore(InventoryCapture capture, Saved superseded) {
        return save(capture, true).thenCompose(saved -> {
            boolean same = superseded != null && saved.backup() != null && superseded.backup() != null
                    && saved.backup().id() == superseded.backup().id();
            return same ? CompletableFuture.completedFuture(superseded) : discard(superseded).thenApply(ignored -> saved);
        });
    }

    /** The restore happened: {@code before} stays, and the surplus goes. Never fails. */
    CompletableFuture<Void> confirm(Saved before) {
        if (before == null || before.decision() != BackupRules.Decision.STORE) {
            return CompletableFuture.completedFuture(null);
        }
        provisional.remove(before.backup().id());
        return prune(before.backup());
    }

    /**
     * The restore did not happen, so nothing needs {@code before} - unless
     * the player left with just that and it is their newest backup, see
     * {@link #store}. Never fails.
     */
    CompletableFuture<Void> discard(Saved before) {
        if (before == null || before.decision() != BackupRules.Decision.STORE) {
            return CompletableFuture.completedFuture(null);
        }
        BackupSummary backup = before.backup();
        return inOrder(backup.playerId(), () -> provisional.remove(backup.id())
                ? repository.delete(backup.id()) : CompletableFuture.<Void>completedFuture(null)).exceptionally(error -> {
                    logger.log(Level.WARNING, "Could not delete inventory backup #" + backup.id() + ", which is not needed any more", error);
                    return null;
                });
    }

    private CompletableFuture<Saved> save(InventoryCapture capture, boolean before) {
        int limit = keep.applyAsInt(capture.cause());
        if (limit <= 0) {
            return CompletableFuture.completedFuture(new Saved(BackupRules.Decision.OFF, null));
        }
        return inOrder(capture.playerId(), () -> scheduler.supplyAsync(() -> packer.pack(capture))
                .thenCompose(packed -> repository.newest(capture.playerId())
                        .thenCompose(newest -> store(capture, packed, newest.orElse(null), limit, before))));
    }

    private CompletableFuture<Saved> store(
            InventoryCapture capture, InventoryPacker.Packed packed, BackupRepository.Newest newest, int limit, boolean before) {
        BackupRules.Decision decision = BackupRules.decide(capture.cause(), limit, packed, capture.vitals().level(), newest);
        if (decision != BackupRules.Decision.STORE) {
            boolean unchanged = decision == BackupRules.Decision.UNCHANGED;
            if (unchanged && !before) {
                // Somebody relies on it now, whatever becomes of the restore it was made for.
                provisional.remove(newest.summary().id());
            }
            return CompletableFuture.completedFuture(new Saved(decision, unchanged ? newest.summary() : null));
        }
        return repository.largest().thenCompose(most -> {
            if (packed.stored().size() > most) {
                return CompletableFuture.failedFuture(new IllegalStateException("the items take " + megabytes(packed.stored().size())
                        + " MB, more than this database takes at once (" + megabytes(most)
                        + " MB; with MySQL its setting max_allowed_packet decides)"));
            }
            BackupSummary summary = new BackupSummary(0, capture.playerId(), capture.playerName(), capture.cause(), capture.takenAt(),
                    capture.place(), capture.vitals(), packed.counts(), capture.death(), capture.takenBy(), 0, null, null, 0);
            return repository.insert(summary, packed.fingerprint(), packed.stored());
        }).thenCompose(stored -> {
            Saved saved = new Saved(BackupRules.Decision.STORE, stored);
            if (before) {
                provisional.add(stored.id());
                return CompletableFuture.completedFuture(saved);
            }
            return prune(stored).thenApply(ignored -> saved);
        });
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1024.0 / 1024.0);
    }

    /** Deletes what is too much now that {@code stored} exists. */
    private CompletableFuture<Void> prune(BackupSummary stored) {
        int limit = Math.max(1, keep.applyAsInt(stored.cause()));
        return repository.prune(stored.playerId(), stored.cause(), limit, bytesPerPlayer.getAsLong()).handle((removed, error) -> {
            if (error != null) {
                // The backup itself is safe; the next one cleans up.
                logger.log(Level.WARNING, "Could not clean up older inventory backups of " + stored.playerName(), error);
            }
            return null;
        });
    }

    public CompletableFuture<List<BackupSummary>> of(UUID playerId, BackupCause cause, int limit) {
        return repository.find(playerId, cause, limit);
    }

    /** The newest backups of every player. */
    public CompletableFuture<List<BackupSummary>> recent(BackupCause cause, int limit) {
        return repository.find(null, cause, limit);
    }

    /**
     * @param cause {@code null} for the newest of any cause
     * @param shown which ones may be named, see {@link HiddenPlayers}
     */
    public CompletableFuture<Optional<BackupSummary>> newest(UUID playerId, BackupCause cause, Predicate<BackupSummary> shown) {
        return repository.find(playerId, cause, MOST_SHOWN).thenApply(found -> found.stream().filter(shown).findFirst());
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

    /** The items given out of a backup on their own. */
    public CompletableFuture<List<Handout>> handouts(long id) {
        return repository.handouts(id);
    }

    /** See {@link BackupRepository#markHandedOut}. */
    public CompletableFuture<Boolean> markHandedOut(BackupSummary backup, Handout next, Handout before) {
        return repository.markHandedOut(backup, next, before);
    }

    public CompletableFuture<Void> unmarkHandedOut(BackupSummary backup, Handout next, Handout before) {
        return repository.unmarkHandedOut(backup, next, before);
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
