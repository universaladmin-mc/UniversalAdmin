package dev.universaladmin.gui;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/**
 * The buttons other modules and extensions add to a player's profile page -
 * see {@link PlayerMenuEntry}. Replaces per-module service links (the old
 * {@code ModerationPlayerLink}): any module, built-in or not, contributes the
 * same way, and the Players module never imports the contributor.
 */
public final class PlayerMenuRegistry {

    private final Map<String, PlayerMenuEntry> entries = new ConcurrentHashMap<>();
    private final UnaryOperator<PlayerMenuEntry> guard;

    public PlayerMenuRegistry() {
        this(UnaryOperator.identity());
    }

    /**
     * @param guard makes of an entry the one that pages get to see, so that
     *              an entry that throws does not take the page away
     * @since 2.5
     */
    public PlayerMenuRegistry(UnaryOperator<PlayerMenuEntry> guard) {
        this.guard = guard;
    }

    /** @throws IllegalStateException if an entry with the same id is already registered */
    public void register(PlayerMenuEntry entry) {
        if (entries.putIfAbsent(entry.id(), guard.apply(entry)) != null) {
            throw new IllegalStateException("Player menu entry already registered: " + entry.id());
        }
    }

    public void unregister(String id) {
        entries.remove(id);
    }

    /** Every entry, sorted by {@link PlayerMenuEntry#order()} and then id. */
    public List<PlayerMenuEntry> entries() {
        return entries.values().stream()
                .sorted(Comparator.comparingInt(PlayerMenuEntry::order).thenComparing(PlayerMenuEntry::id))
                .toList();
    }
}
