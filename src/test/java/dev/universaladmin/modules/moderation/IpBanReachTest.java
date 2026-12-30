package dev.universaladmin.modules.moderation;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.modules.moderation.alts.AltMatch;
import dev.universaladmin.modules.moderation.alts.AltService;
import dev.universaladmin.status.Nicks;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/** Whom the question before an IP ban names, if somebody on that address has a nick. */
class IpBanReachTest {

    private final AltService alts = mock(AltService.class);
    private final IpBanReach reach = new IpBanReach(alts);

    @Test
    void theOthersAreCalledAsTheReaderKnowsThem() {
        try (NickedPlayer server = new NickedPlayer()) {
            onOneAddress(server);
            when(alts.accountsAt(any())).thenReturn(CompletableFuture.completedFuture(List.of(
                    new AltMatch(server.id, REAL, 1, Instant.now(), false), new AltMatch(UUID.randomUUID(), "Steve", 1, Instant.now(), false))));
            PlayerRef aide = new PlayerRef(server.aide.getUniqueId(), "Aide");

            // The nicked player is here and in the database, and is one person.
            assertEquals(List.of("Steve", REAL).stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), reach.of(aide, server.lead).join().others());
            lenient().when(server.lead.hasPermission(Nicks.SEE_REAL_NAME.value())).thenReturn(false);
            assertEquals(List.of("Steve", NICK), reach.of(aide, server.lead).join().others());
        }
    }

    /** By the real name they are offline, and somebody offline has no address here. */
    @Test
    void theRealNameHasNoReach() {
        try (NickedPlayer server = new NickedPlayer()) {
            onOneAddress(server);

            assertEquals(IpBanReach.Reach.UNKNOWN, reach.of(server.byRealName(), server.aide).join());
        }
    }

    private static void onOneAddress(NickedPlayer server) {
        for (Player player : List.of(server.player, server.aide, server.lead)) {
            when(player.getAddress()).thenReturn(new InetSocketAddress("203.0.113.7", 40_000));
        }
    }
}
