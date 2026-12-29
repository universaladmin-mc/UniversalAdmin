package dev.universaladmin.update;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Every plugin {@code /admin update} covers and how it stands, UniversalAdmin
 * first - what staff see before they confirm anything.
 *
 * @param at when it was made
 */
public record UpdateList(Instant at, List<UpdateEntry> entries) {

    public UpdateList {
        entries = List.copyOf(entries);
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

    Optional<UpdateEntry> core() {
        return entries.stream().filter(entry -> entry.target().isCore()).findFirst();
    }
}
