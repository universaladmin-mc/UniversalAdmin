package dev.universaladmin.modules.players;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        PlayerProfile here = PlayerProfile.firstVisit(left.id(), "Juniper_V", now);
        PlayerProfile back = here.withLastSeen("Juniper_V", now.plusSeconds(3600)).joined("Juniper_V", now.plusSeconds(3620), false);

        assertEquals(now, here.beforeThisVisit().lastSeen());
        assertEquals(now, back.beforeThisVisit().lastSeen(), "not that they were here a moment ago");
    }

    /** Everybody is back within a minute of the restart that installed the update - or is on a server that is not updated yet. */
    @Test
    void aProfileFromBeforeTheUpdateSaysWhenTheyWereLastSeen() {
        PlayerProfile here = left.joined("Juniper_V", yesterday.plusSeconds(20), false);

        assertEquals(yesterday, here.beforeThisVisit().lastSeen(), "not the first join, months ago");
        assertEquals(yesterday, left.beforeThisVisit().lastSeen());
        assertEquals(yesterday, left.joined("Juniper_V", now, true).beforeThisVisit().lastSeen());
    }
}
