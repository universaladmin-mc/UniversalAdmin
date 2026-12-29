package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerRef;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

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
        assertEquals(List.of(ben, ruben, benK, benno), FindPlayer.ranked(found, "Ben", Set.of(ruben.id())));
        assertEquals(List.of(benno, ben, benK, ruben), FindPlayer.ranked(found, "be", Set.of(benno.id())));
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

    private static PlayerRef player(String name) {
        return new PlayerRef(UUID.randomUUID(), name);
    }
}
