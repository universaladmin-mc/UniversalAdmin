package dev.universaladmin.health;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The checks modules and extensions add to {@code /admin doctor}. A service
 * ({@code services().get(HealthCheckRegistry.class)}); a module uses
 * {@link dev.universaladmin.module.ModuleContext#registerHealthCheck}, which
 * also removes the check again.
 *
 * @since 2.5
 */
public final class HealthCheckRegistry {

    /**
     * @param id   unique; its namespace is that of the module it came from
     * @param name what it looks at, in one or two words
     */
    public record Entry(Key id, MessageKey name, HealthCheck check) {

        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(check, "check");
        }
    }

    private static final String RESERVED_NAMESPACE = Key.core("doctor").namespace();

    private final Map<Key, Entry> entries = new ConcurrentHashMap<>();

    /**
     * @throws IllegalStateException    if there already is a check with this id
     * @throws IllegalArgumentException for the namespace {@code core}: those are UniversalAdmin's own checks
     */
    public void register(Entry entry) {
        if (RESERVED_NAMESPACE.equals(entry.id().namespace())) {
            throw new IllegalArgumentException("The health check " + entry.id() + " uses the reserved namespace '"
                    + RESERVED_NAMESPACE + "' - use the one of your extension");
        }
        if (entries.putIfAbsent(entry.id(), entry) != null) {
            throw new IllegalStateException("Health check already registered: " + entry.id());
        }
    }

    public void unregister(Key id) {
        entries.remove(id);
    }

    /** Every check, by id. */
    public List<Entry> all() {
        return entries.values().stream().sorted(Comparator.comparing(entry -> entry.id().toString())).toList();
    }
}
