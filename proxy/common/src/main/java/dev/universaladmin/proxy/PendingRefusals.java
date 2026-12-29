package dev.universaladmin.proxy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Refusals a bypass node may lift, from the login until the player's
 * permissions are known - for a proxy that knows them only after it.
 *
 * <p>A login does not always get that far (the client gives up, another
 * plugin refuses it), so what it left behind must neither count for the next
 * one nor stay forever.
 */
public final class PendingRefusals {

    private static final long LIFETIME_MILLIS = 60_000;

    private record Entry(List<ProxyChecks.Refusal> refusals, long createdAt) {
    }

    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();

    /** The result of a new login - replaces that of an earlier one; an empty list means nothing is held against it. */
    public void login(UUID playerId, List<ProxyChecks.Refusal> refusals, long nowMillis) {
        entries.values().removeIf(entry -> nowMillis - entry.createdAt() > LIFETIME_MILLIS);
        if (refusals.isEmpty()) {
            entries.remove(playerId);
        } else {
            entries.put(playerId, new Entry(refusals, nowMillis));
        }
    }

    /** What the player's login left to decide; empty if nothing. */
    public List<ProxyChecks.Refusal> take(UUID playerId) {
        Entry entry = entries.remove(playerId);
        return entry == null ? List.of() : entry.refusals();
    }

    int size() {
        return entries.size();
    }
}
