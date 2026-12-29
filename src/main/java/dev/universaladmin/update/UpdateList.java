package dev.universaladmin.update;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Every plugin {@code /admin update} covers and how it stands, UniversalAdmin
 * first - what staff see before they confirm anything.
 *
 * @param at      when it was made
 * @param stopped the extensions that would not run any more with the new UniversalAdmin in it
 */
public record UpdateList(Instant at, List<UpdateEntry> entries, List<StoppedExtension> stopped) {

    public UpdateList {
        entries = List.copyOf(entries);
        stopped = List.copyOf(stopped);
    }

    /** What {@code /admin update confirm} would install. */
    public List<UpdateEntry> installable() {
        return with(UpdateEntry.Status.AVAILABLE);
    }

    public List<UpdateEntry> with(UpdateEntry.Status status) {
        return entries.stream().filter(entry -> entry.status() == status).toList();
    }

    /** The entry of a plugin, whatever the capitals. */
    public Optional<UpdateEntry> find(String name) {
        return entries.stream().filter(entry -> entry.name().equalsIgnoreCase(name)).findFirst();
    }

    /** Whether the list also offers a version of {@code extension} that runs with the new UniversalAdmin. */
    public boolean offersNewerOf(StoppedExtension extension) {
        return find(extension.name()).filter(entry -> entry.status() == UpdateEntry.Status.AVAILABLE)
                .filter(entry -> SemanticVersion.isAtLeast(entry.newest(), extension.oldest())).isPresent();
    }

    Optional<UpdateEntry> core() {
        return entries.stream().filter(entry -> entry.target().isCore()).findFirst();
    }
}
