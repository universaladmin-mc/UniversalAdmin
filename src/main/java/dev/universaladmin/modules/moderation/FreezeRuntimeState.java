package dev.universaladmin.modules.moderation;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory "who is frozen right now" - {@link FreezeGuardListener} reads
 * this on every move/teleport/interact/inventory/command event, never the
 * database (see {@link VanishRuntimeState} for the identical reasoning).
 * Populated by {@code FreezeAction}/{@code UnfreezeAction} on toggle and by
 * one async lookup on join. Who froze the player and since when is kept
 * for {@link FreezeDisplay}'s marker.
 */
public final class FreezeRuntimeState {

    /** Who froze a player and when; {@code by} is empty when that is not known. */
    public record Freeze(String by, Instant since) {
    }

    private final Map<UUID, Freeze> frozen = new ConcurrentHashMap<>();
    /**
     * Freezes loaded while a player logs in, until they have joined. Kept
     * apart because a second login ends the first session in between - its
     * quit unfreezes the player here.
     */
    private final Map<UUID, Freeze> joining = new ConcurrentHashMap<>();

    public boolean isFrozen(UUID playerId) {
        return frozen.containsKey(playerId);
    }

    public Optional<Freeze> freeze(UUID playerId) {
        return Optional.ofNullable(frozen.get(playerId));
    }

    public void freeze(UUID playerId, String by, Instant since) {
        frozen.put(playerId, new Freeze(by == null ? "" : by, since == null ? Instant.now() : since));
    }

    /** What the database says while {@code playerId} logs in - {@code null} for "not frozen", which also clears what is left from before. */
    void login(UUID playerId, Freeze freeze) {
        if (freeze == null) {
            joining.remove(playerId);
            frozen.remove(playerId);
        } else {
            joining.put(playerId, freeze);
            frozen.put(playerId, freeze);
        }
    }

    /** The player is in: the freeze loaded at login applies, whatever ended in the meantime. */
    void joined(UUID playerId) {
        Freeze freeze = joining.remove(playerId);
        if (freeze != null) {
            frozen.put(playerId, freeze);
        }
    }

    /** The player left - they are frozen again by the next {@link #login}. */
    void left(UUID playerId) {
        frozen.remove(playerId);
    }

    public void setFrozen(UUID playerId, boolean value) {
        if (value) {
            frozen.putIfAbsent(playerId, new Freeze("", Instant.now()));
        } else {
            joining.remove(playerId);
            frozen.remove(playerId);
        }
    }
}
