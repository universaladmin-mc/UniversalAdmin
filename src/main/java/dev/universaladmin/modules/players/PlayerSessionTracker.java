package dev.universaladmin.modules.players;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory "when did this player log in" tracker backing {@link
 * PlayerSnapshot#sessionDuration()}. Deliberately not a {@link
 * dev.universaladmin.storage.Repository} - a current session's start time is
 * exactly the kind of ephemeral, process-lifetime-only state docs/development/architecture-rules.md's
 * "a repository only when data actually needs to persist" rule says shouldn't
 * be persisted; it's meaningless after a restart anyway (the player would
 * already be offline).
 */
public final class PlayerSessionTracker {

    /**
     * What was known about a player when their session began. For whoever may
     * not know that they are online it still is all there is to know.
     *
     * @param seen     when they were last seen, {@code null} if never before
     * @param playtime how long they had played
     */
    public record Before(Instant seen, Duration playtime) {
    }

    private final Map<UUID, Instant> loginTimes = new ConcurrentHashMap<>();
    private final Map<UUID, Before> before = new ConcurrentHashMap<>();

    public void recordLogin(UUID playerId) {
        loginTimes.put(playerId, Instant.now());
    }

    public void recordBefore(UUID playerId, Before known) {
        before.put(playerId, known);
    }

    public void recordLogout(UUID playerId) {
        loginTimes.remove(playerId);
        before.remove(playerId);
    }

    /** Empty for somebody offline, and for whoever was online when the plugin started. */
    public Optional<Before> before(UUID playerId) {
        return Optional.ofNullable(before.get(playerId));
    }

    /** Empty if {@code playerId} isn't currently tracked as logged in (offline, or never recorded). */
    public Optional<Duration> sessionDuration(UUID playerId) {
        Instant loginTime = loginTimes.get(playerId);
        return loginTime == null ? Optional.empty() : Optional.of(Duration.between(loginTime, Instant.now()));
    }
}
