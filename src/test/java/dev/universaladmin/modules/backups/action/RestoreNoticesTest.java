package dev.universaladmin.modules.backups.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreOutcome;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.notification.StaffAlerts;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A restore for somebody nicked had to wait: whoever asked for it hears of it by the name they asked with. */
class RestoreNoticesTest {

    private final NickedPlayer server = new NickedPlayer();
    private final StaffAlerts alerts = mock(StaffAlerts.class);
    private final RestoreNotices notices = new RestoreNotices(RealMessages.load("en_US"), alerts);
    private final List<String> aide = heardBy(server.aide);
    private final List<String> lead = heardBy(server.lead);

    @BeforeEach
    void leadWatchesOverAll() {
        when(alerts.wants(any(), any())).thenAnswer(call -> server.lead.equals(call.getArgument(0)));
    }

    @AfterEach
    void close() {
        server.close();
    }

    private static List<String> heardBy(Player staff) {
        List<String> heard = new ArrayList<>();
        doAnswer(call -> heard.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(staff).sendMessage(any(Component.class));
        return heard;
    }

    private RestoreOrder orderedBy(Player staff, String askedAs) {
        return new RestoreOrder(server.id, NickedPlayer.REAL, 7, RestoreScope.EVERYTHING, null, staff.getName(), staff.getUniqueId(),
                Instant.now(), askedAs);
    }

    private static RestoreOutcome.Applied applied() {
        return new RestoreOutcome.Applied(null, RestoreScope.EVERYTHING, null, 0);
    }

    @Test
    void theNickTheyAskedWithComesBack() {
        notices.tellStaff(orderedBy(server.aide, NickedPlayer.NICK), applied());

        assertEquals(1, aide.size());
        assertTrue(aide.getFirst().contains(NickedPlayer.NICK) && !aide.getFirst().contains(NickedPlayer.REAL), aide.getFirst());

        notices.tellGivenUp(new RestoreOutcome.GivenUp(orderedBy(server.aide, NickedPlayer.NICK), RestoreOutcome.Obstacle.UNSTEADY));
        assertEquals(2, aide.size());
        assertTrue(aide.get(1).contains(NickedPlayer.NICK) && !aide.get(1).contains(NickedPlayer.REAL), aide.get(1));
        assertTrue(lead.getFirst().contains(NickedPlayer.REAL), lead.getFirst());
    }

    /** That somebody of that name is here would tell who is behind the nick. */
    @Test
    void whoAskedForThemByTheRealNameHearsNothing() {
        notices.tellStaff(orderedBy(server.aide, NickedPlayer.REAL), applied());
        notices.tellStaff(orderedBy(server.aide, null), applied());

        assertEquals(List.of(), aide);
    }

    /** Neither that the nick has ended, nor who it was. */
    @Test
    void noThingIsHeardOfANickThatIsGone() {
        server.unnicked();

        notices.tellStaff(orderedBy(server.aide, NickedPlayer.NICK), applied());

        assertEquals(List.of(), aide);
    }

    @Test
    void whoMayKnowReadsTheRealName() {
        notices.tellStaff(orderedBy(server.lead, NickedPlayer.NICK), applied());

        assertTrue(lead.getFirst().contains(NickedPlayer.REAL), lead.getFirst());
    }

    @Test
    void whoCannotSeeThemHearsNothing() {
        when(server.aide.canSee(server.player)).thenReturn(false);

        notices.tellStaff(orderedBy(server.aide, NickedPlayer.NICK), applied());

        assertEquals(List.of(), aide);
    }
}
