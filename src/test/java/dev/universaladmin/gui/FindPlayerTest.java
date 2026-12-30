package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.status.Nicks;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The one who is meant is at the top of the list, not somewhere in the alphabet. */
class FindPlayerTest {

    private final PlayerRef ben = player("ben");
    private final PlayerRef benK = player("Ben_K");
    private final PlayerRef benno = player("Benno");
    private final PlayerRef ruben = player("Ruben");

    @Test
    void theExactNameComesFirstThenWhoIsOnlineThenWhoseNameStartsWithIt() {
        List<PlayerRef> found = List.of(ruben, benno, benK, ben);

        assertEquals(List.of(ben, benK, benno, ruben), FindPlayer.ranked(found, "Ben", Set.of()));
        assertEquals(List.of(ben, ruben, benK, benno), FindPlayer.ranked(found, "Ben", Set.of(ruben)));
        assertEquals(List.of(benno, ben, benK, ruben), FindPlayer.ranked(found, "be", Set.of(benno)));
    }

    /** Extensions may have their own directory from before the search existed. */
    @Test
    void aDirectoryWithoutASearchFindsTheExactName() {
        PlayerDirectory old = new PlayerDirectory() {
            @Override
            public CompletableFuture<Optional<PlayerRef>> findByName(String name) {
                return CompletableFuture.completedFuture(Optional.of(ben).filter(player -> player.name().equalsIgnoreCase(name)));
            }

            @Override
            public CompletableFuture<Optional<PlayerRef>> findById(UUID playerId) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
        };

        assertEquals(List.of(ben), old.search("BEN", 10).join());
        assertEquals(List.of(), old.search("Be", 10).join());
    }

    /** The directory only knows real names, so somebody nicked was found by none of the names they are shown under. */
    @Test
    void somebodyNickedIsFoundByTheNick() {
        PlayerRef nilo = player("Nilo");
        PlayerRef falke = new PlayerRef(nilo.id(), "Falke");
        Player nicked = mock(Player.class);
        Player helper = mock(Player.class);
        Player moderator = mock(Player.class);
        when(helper.canSee(nicked)).thenReturn(true);
        when(moderator.canSee(nicked)).thenReturn(true);
        when(helper.getUniqueId()).thenReturn(UUID.randomUUID());
        when(moderator.getUniqueId()).thenReturn(UUID.randomUUID());
        when(moderator.hasPermission(Nicks.SEE_REAL_NAME.value())).thenReturn(true);
        Nicks nicks = mock(Nicks.class);
        Nicks.Nick nick = new Nicks.Nick(nilo.id(), "Falke", "Nilo", null, null);
        when(nicks.nick(nilo.id())).thenReturn(Optional.of(nick));
        ServiceRegistry services = new ServiceRegistry();
        services.register(Nicks.class, nicks);
        UniversalAdmin platform = mock(UniversalAdmin.class);
        when(platform.services()).thenReturn(services);

        UniversalAdminProvider.register(platform);
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(nilo.id())).thenReturn(nicked);

            assertEquals(List.of(falke), FindPlayer.nicked(helper, "alk", List.of(), List.of(nick), null));
            assertEquals(List.of(), FindPlayer.nicked(helper, "nil", List.of(nilo), List.of(nick), null));
            // "l" is in both names: for the helper two players, for whoever sees the real name one.
            assertEquals(List.of(falke), FindPlayer.nicked(helper, "l", List.of(nilo), List.of(nick), null));
            assertEquals(List.of(), FindPlayer.nicked(moderator, "l", List.of(nilo), List.of(nick), null));

            when(helper.canSee(nicked)).thenReturn(false);
            assertEquals(List.of(), FindPlayer.nicked(helper, "falk", List.of(), List.of(nick), null), "vanished");
            assertEquals(List.of(falke), FindPlayer.nicked(helper, "falke", List.of(), List.of(nick), null), "like somebody who left");
        } finally {
            UniversalAdminProvider.unregister(platform);
        }
    }

    private static PlayerRef player(String name) {
        return new PlayerRef(UUID.randomUUID(), name);
    }
}
