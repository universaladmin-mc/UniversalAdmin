package dev.universaladmin.modules.chat.protection;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Storage of {@link Violation}s, newest first. Every call returns immediately and runs off the main thread. */
public interface ViolationRepository {

    CompletableFuture<Void> save(Violation violation);

    /** The last violations of everyone, or only those of {@code rule} if it is not {@code null}. */
    CompletableFuture<List<Violation>> recent(ProtectionRule rule, int limit);

    CompletableFuture<List<Violation>> byPlayer(UUID playerId, int limit);

    /** Deletes everything older than {@code cutoff}; how many rows went. */
    CompletableFuture<Integer> deleteBefore(Instant cutoff);
}
