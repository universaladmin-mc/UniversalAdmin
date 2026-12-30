package dev.universaladmin.modules.backups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A backup taken since a vanished player joined tells whoever sees it that they are online. */
class HiddenPlayersTest {

    private final Instant joined = Instant.parse("2026-12-01T12:00:00Z");
    private final BackupSummary before = backup(1, joined.minusSeconds(60));
    private final BackupSummary atJoin = backup(2, joined);
    private final BackupSummary since = backup(3, joined.plusSeconds(60));
    private final List<BackupSummary> all = List.of(since, atJoin, before);

    private final NetworkService network = mock(NetworkService.class);
    private final Player steve = mock(Player.class);
    private final Player helper = mock(Player.class);

    @BeforeEach
    void steveIsOnline() {
        when(steve.getUniqueId()).thenReturn(Captures.STEVE);
        when(steve.getLastLogin()).thenReturn(joined.toEpochMilli());
        when(helper.getUniqueId()).thenReturn(UUID.randomUUID());
        when(helper.canSee(steve)).thenReturn(true);
    }

    private static BackupSummary backup(long id, Instant at) {
        return new BackupSummary(id, Captures.STEVE, "Steve", BackupCause.QUIT, at, new BackupSummary.Place(null, "world", 0.0, 64.0, 0.0),
                new BackupSummary.Vitals(0, 0, 20, 20, "SURVIVAL"), new BackupSummary.Counts(1, 1, 0), null, null, 0, null, null, 0);
    }

    private List<BackupSummary> shownTo(Player viewer) {
        return HiddenPlayers.from(viewer, List.of(steve, helper), network).without(all);
    }

    @Test
    void whoCanSeeThemSeesEverything() {
        assertEquals(all, shownTo(helper));
    }

    @Test
    void whoCannotSeeThemSeesWhatWasBeforeTheyCame() {
        when(helper.canSee(steve)).thenReturn(false);

        assertEquals(List.of(before), shownTo(helper));
        assertEquals(all, shownTo(steve), "nobody is hidden from themselves");
    }

    @Test
    void vanishedOnAnotherServerIsHiddenToo() {
        when(network.enabled()).thenReturn(true);
        when(network.vanished(Captures.STEVE)).thenReturn(true);
        when(network.players()).thenReturn(List.of(new NetworkPlayer(Captures.STEVE, "Steve", "skyblock", joined),
                new NetworkPlayer(null, "Somebody", "lobby", null)));

        assertEquals(List.of(before), HiddenPlayers.from(helper, List.of(helper), network).without(all));

        when(helper.hasPermission("universaladmin.bypass.vanish")).thenReturn(true);
        assertEquals(all, HiddenPlayers.from(helper, List.of(helper), network).without(all));
    }

    /** A backup made while a nicked player plays tells whoever looks at those of the real name that they are here. */
    @Test
    void askedForByTheRealNameANickedPlayerIsHiddenToo() {
        try (NickedPlayer server = new NickedPlayer()) {
            when(server.player.getLastLogin()).thenReturn(joined.toEpochMilli());
            BackupSummary earlier = new BackupSummary(1, server.id, NickedPlayer.REAL, BackupCause.QUIT, joined.minusSeconds(60), before.place(),
                    before.vitals(), before.counts(), null, null, 0, null, null, 0);
            BackupSummary since = new BackupSummary(2, server.id, NickedPlayer.REAL, BackupCause.QUIT, joined.plusSeconds(60), before.place(),
                    before.vitals(), before.counts(), null, null, 0, null, null, 0);
            List<BackupSummary> both = List.of(since, earlier);

            assertEquals(List.of(earlier), HiddenPlayers.from(server.aide, network, server.byRealName()).without(both));
            assertEquals(both, HiddenPlayers.from(server.aide, network, server.byNick()).without(both));
            assertEquals(both, HiddenPlayers.from(server.lead, network, server.byRealName()).without(both));
        }
    }
}
