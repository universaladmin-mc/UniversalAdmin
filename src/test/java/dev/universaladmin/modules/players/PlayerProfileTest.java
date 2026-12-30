package dev.universaladmin.modules.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What is left of a visit nobody is to know of. */
class PlayerProfileTest {

    private final Instant first = Instant.parse("2026-05-01T12:00:00Z");
    private final Instant yesterday = Instant.parse("2026-12-28T20:00:00Z");
    private final Instant now = Instant.parse("2026-12-29T12:00:00Z");
    private final PlayerProfile left = new PlayerProfile(UUID.randomUUID(), "Juniper_V", first, yesterday);

    @Test
    void whoComesWasLastSeenWhenTheyLeft() {
        PlayerProfile here = left.joined("Juniper_V", now, false);

        assertEquals(now, here.lastSeen());
        assertEquals(yesterday, here.seenBefore());
        assertEquals(yesterday, here.beforeThisVisit().lastSeen());
        assertEquals(yesterday, here.withLastSeen("Juniper_V", now.plusSeconds(3600)).beforeThisVisit().lastSeen(), "however long they stay");
    }

    /** Or a visit would begin with every change of the server, and "yesterday" be a minute ago. */
    @Test
    void whoSwitchesServersOrComesRightBackIsStillOnTheSameVisit() {
        PlayerProfile here = left.joined("Juniper_V", now, false);
        Instant hoursLater = now.plusSeconds(7200);

        assertEquals(yesterday, here.joined("Juniper_V", hoursLater, true).seenBefore());
        assertEquals(yesterday, here.joined("Juniper_V", now.plusSeconds(20), false).seenBefore());
        assertEquals(now, here.joined("Juniper_V", hoursLater, false).seenBefore());
    }

    @Test
    void onTheFirstVisitThereIsNothingBefore() {
        PlayerProfile isNew = new PlayerProfile(left.id(), "Juniper_V", now, now);

        assertNull(isNew.seenBefore());
        assertEquals(now, isNew.withLastSeen("Juniper_V", now.plusSeconds(3600)).beforeThisVisit().lastSeen());
    }
}
