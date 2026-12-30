package dev.universaladmin.modules.players;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable record of what UniversalAdmin knows about a player.
 *
 * @param seenBefore when they were last seen before the visit that goes on, or ended with {@code lastSeen}: all there
 *                   is to know for whoever may not know that they are online. {@code firstJoin} on the first visit.
 *                   {@code null} if they have not come since UniversalAdmin 2.6: {@code lastSeen} is that moment then
 */
public record PlayerProfile(UUID id, String lastKnownName, Instant firstJoin, Instant lastSeen, Instant seenBefore) {

    /** Whoever is back that soon never really left: they changed their nick, or the server. */
    private static final Duration SAME_VISIT = Duration.ofMinutes(1);

    public PlayerProfile(UUID id, String lastKnownName, Instant firstJoin, Instant lastSeen) {
        this(id, lastKnownName, firstJoin, lastSeen, null);
    }

    /** Of somebody who has never been here before. */
    static PlayerProfile firstVisit(UUID id, String name, Instant now) {
        return new PlayerProfile(id, name, now, now, now);
    }

    public PlayerProfile withLastSeen(String name, Instant seenAt) {
        return new PlayerProfile(id, name, firstJoin, seenAt, seenBefore);
    }

    /** @param fromOtherServer whether they are still on another server of the network - the visit goes on, however long it was */
    PlayerProfile joined(String name, Instant now, boolean fromOtherServer) {
        boolean sameVisit = fromOtherServer || lastSeen.plus(SAME_VISIT).isAfter(now);
        return new PlayerProfile(id, name, firstJoin, now, sameVisit ? earlier() : lastSeen);
    }

    /** As it was before they came, for whoever may not know that they are online. */
    PlayerProfile beforeThisVisit() {
        return new PlayerProfile(id, lastKnownName, firstJoin, earlier());
    }

    private Instant earlier() {
        return seenBefore != null ? seenBefore : lastSeen;
    }
}
