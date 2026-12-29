package dev.universaladmin.update;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * The plugins the update check and {@code /admin update} cover - UniversalAdmin
 * itself from startup, extensions as they register (and leave again when
 * they are disabled), and those installed that UniversalAdmin recognizes
 * although they did not register ({@link OfficialExtensions}). Read on every
 * check, so a change applies to the next one; safe from any thread.
 */
public final class UpdateTargets {

    /** UniversalAdmin's own repository - its releases carry the core jar as {@link #CORE_ASSET_PREFIX}{@code <version>.jar}. */
    public static final String CORE_REPOSITORY = "universaladmin-mc/UniversalAdmin";
    public static final String CORE_ASSET_PREFIX = "universaladmin-core-";

    private final Map<String, UpdateTarget> targets = new ConcurrentHashMap<>();
    /** The repository every plugin named since the start, also of those that are switched off by now. */
    private final Map<String, String> named = new ConcurrentHashMap<>();
    private final Supplier<List<UpdateTarget>> recognized;

    public UpdateTargets() {
        this(List::of);
    }

    /** @param recognized the installed plugins whose repository is known without their help; called from any thread */
    public UpdateTargets(Supplier<List<UpdateTarget>> recognized) {
        this.recognized = recognized;
    }

    /** Adds {@code target}, replacing one with the same name. */
    public void add(UpdateTarget target) {
        targets.put(target.name(), target);
        named.put(target.name(), target.repository());
    }

    public void remove(String name) {
        targets.remove(name);
    }

    /** Every target, UniversalAdmin first, then by name. */
    public List<UpdateTarget> all() {
        return Stream.concat(targets.values().stream(), recognized.get().stream().filter(this::isMissing))
                .sorted(Comparator.comparing(UpdateTarget::isCore).reversed()
                        .thenComparing(UpdateTarget::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** What a plugin says itself counts: one with a repository of its own is somebody's version of an extension, and stays that. */
    private boolean isMissing(UpdateTarget extension) {
        return !targets.containsKey(extension.name())
                && extension.repository().equalsIgnoreCase(named.getOrDefault(extension.name(), extension.repository()));
    }
}
