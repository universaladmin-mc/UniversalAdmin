package dev.universaladmin.schedule;

import dev.universaladmin.core.id.Key;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * What a task of the schedule can do - see {@link TaskKind}. Tasks of a kind
 * that is not registered (any more) stay stored and wait: they do not run,
 * and the menu says why.
 *
 * @since 2.4
 */
public final class TaskKindRegistry {

    private final Map<Key, TaskKind> kinds = new LinkedHashMap<>();

    /**
     * Extensions use {@code ModuleContext#registerTaskKind}, which takes it out again when they are switched off.
     *
     * @throws IllegalStateException if a kind with the same id is already registered
     */
    public synchronized void register(TaskKind kind) {
        if (kinds.putIfAbsent(Objects.requireNonNull(kind.id(), "id"), kind) != null) {
            throw new IllegalStateException("Task kind already registered: " + kind.id());
        }
    }

    public synchronized void unregister(Key id) {
        kinds.remove(id);
    }

    public synchronized Optional<TaskKind> get(Key id) {
        return Optional.ofNullable(kinds.get(id));
    }

    /** Every kind in the order they were registered: UniversalAdmin's own, then those of extensions. */
    public synchronized List<TaskKind> kinds() {
        return List.copyOf(kinds.values());
    }
}
