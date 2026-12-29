package dev.universaladmin.modules.schedule;

import dev.universaladmin.storage.Repository;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The tasks, and what each server did with them. Deleting a task deletes its states. */
public interface ScheduleRepository extends Repository<ScheduledTask, Long> {

    /** The states of every task on one server ({@link dev.universaladmin.network.ScopeKeys#server}). */
    CompletableFuture<List<TaskState>> findStates(String serverKey);

    /**
     * Stores a changed task.
     *
     * @return {@code false} if it no longer exists - deleted on another server, for example
     */
    CompletableFuture<Boolean> update(ScheduledTask task);

    /** Inserts or replaces the state of one task on one server. */
    CompletableFuture<Void> saveState(TaskState state);
}
