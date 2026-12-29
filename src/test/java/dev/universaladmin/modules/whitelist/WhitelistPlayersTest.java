package dev.universaladmin.modules.whitelist;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.PlayerRef;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The list to choose from only comes up when it is not clear who is meant. */
class WhitelistPlayersTest {

    private final List<PlayerRef> known = Stream.of("Ben_K", "Benno", "Anna", "ben").map(name -> new PlayerRef(UUID.randomUUID(), name)).toList();

    @Test
    void aWholeNameIsThatPlayerEvenIfOthersContainIt() {
        assertEquals(List.of("ben"), names("BEN"));
        assertEquals(List.of("Anna"), names("anna"));
    }

    @Test
    void aPartOfANameFindsEverybodyWithIt() {
        assertEquals(List.of("ben", "Ben_K", "Benno"), names("be"));
        assertEquals(List.of("ben", "Ben_K"), WhitelistPlayers.matching(known, "be", 2).stream().map(PlayerRef::name).toList());
    }

    @Test
    void somebodyWhoWasNeverHereIsNotInTheList() {
        assertEquals(List.of(), names("NewFriend"));
    }

    private List<String> names(String typed) {
        return WhitelistPlayers.matching(known, typed, 50).stream().map(PlayerRef::name).toList();
    }
}
