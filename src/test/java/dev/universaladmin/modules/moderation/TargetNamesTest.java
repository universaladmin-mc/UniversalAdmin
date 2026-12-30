package dev.universaladmin.modules.moderation;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The name a punishment is stored with is the real one, whatever the server calls somebody who has left. */
class TargetNamesTest {

    private final NickedPlayer server = new NickedPlayer();
    private final NetworkService network = mock(NetworkService.class);
    private final PlayerDirectory directory = mock(PlayerDirectory.class);
    private final TargetNames names = new TargetNames(network, server.services);

    /** What was saved about them has the nick for a name - after a crash, or by a version before 2.6. */
    @BeforeEach
    void savedUnderTheNick() {
        OfflinePlayer saved = mock(OfflinePlayer.class);
        when(saved.getName()).thenReturn(NICK);
        server.bukkit.when(() -> Bukkit.getOfflinePlayer(any(UUID.class))).thenReturn(saved);
    }

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    void whoIsHereOrLeftWithTheirNickIsKnownWithoutAProfile() {
        assertEquals(REAL, names.nameOf(server.id).join());
        server.left();
        assertEquals(REAL, names.nameOf(server.id).join());
    }

    /** The nick has ended since: nothing but the profile tells whose it was. */
    @Test
    void theProfileCountsBeforeWhatTheServerSaved() {
        server.left().unnicked();
        server.services.register(PlayerDirectory.class, directory);
        when(directory.findById(server.id)).thenReturn(CompletableFuture.completedFuture(Optional.of(new PlayerRef(server.id, REAL))));

        assertEquals(REAL, names.nameOf(server.id).join());
    }

    @Test
    void theNetworkKnowsWhoeverWasNeverHere() {
        UUID elsewhere = UUID.randomUUID();
        when(network.player(elsewhere)).thenReturn(Optional.of(new NetworkPlayer(elsewhere, "Steve", "survival", null)));
        server.services.register(PlayerDirectory.class, directory);
        when(directory.findById(elsewhere)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("no database")));

        assertEquals("Steve", names.nameOf(elsewhere).join());
    }

    @Test
    void whoNobodyKnowsHasAPartOfTheUuid() {
        server.bukkit.when(() -> Bukkit.getOfflinePlayer(any(UUID.class))).thenReturn(null);
        UUID nobody = UUID.randomUUID();

        assertEquals(nobody.toString().substring(0, 8), names.nameOf(nobody).join());
    }
}
