package dev.universaladmin.modules.schedule;

import dev.universaladmin.storage.Repository;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The tasks, and what each server did with them. Deleting a task deletes its states. */
public interface ScheduleRepository extends Repository<ScheduledTask, Long> {

    /** The states of every task on one server ({@link dev.universaladmin.network.ScopeKeys#server}). */
    CompletableFuture<List<TaskState>> findStates(String serverKey);

    /**
     * Stores a changed task, unless somebody else changed or deleted it since.
     *
     * @param before {@link ScheduledTask#updatedAt} of the version the change was made to
     * @return {@code false} if that is not what is stored any more - another server was faster, for example
     */
    CompletableFuture<Boolean> update(ScheduledTask task, Instant before);

    /** Inserts or replaces the state of one task on one server. */
    CompletableFuture<Void> saveState(TaskState state);
}
