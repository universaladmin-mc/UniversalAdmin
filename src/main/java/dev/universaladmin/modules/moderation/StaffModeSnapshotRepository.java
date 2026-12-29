package dev.universaladmin.modules.moderation;

import dev.universaladmin.storage.Repository;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Persisted staff-mode snapshots of this server, one row per player
 * (existence = "has a pending snapshot"). The servers of a network share the
 * table but not the snapshots: an inventory only exists on the server it was
 * taken on. {@code save} is only ever called by {@code
 * StaffModeService#enter} after confirming {@code findById} is empty -
 * "if a snapshot already exists, don't blindly overwrite it" - this
 * interface itself does not enforce that guard, the service does.
 */
public interface StaffModeSnapshotRepository extends Repository<StaffModeSnapshot, UUID> {

    /** Deletes exactly {@code snapshot} - a newer one of the same player stays. */
    CompletableFuture<Void> delete(StaffModeSnapshot snapshot);
}
