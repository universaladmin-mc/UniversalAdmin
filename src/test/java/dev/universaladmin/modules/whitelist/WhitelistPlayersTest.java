package dev.universaladmin.modules.whitelist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerRef;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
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

    /** Somebody nicked is in the list by both names, like two people: a gap, or "never here", would tell them apart. */
    @Test
    void aNickedPlayerIsFoundByEitherName() {
        try (NickedPlayer server = new NickedPlayer()) {
            assertEquals(List.of(server.byRealName(), server.byNick()), WhitelistPlayers.namesOf(server.player).toList());
            assertEquals(List.of(new PlayerRef(server.aide.getUniqueId(), "Aide")), WhitelistPlayers.namesOf(server.aide).toList());
            assertEquals(server.byRealName(), WhitelistPlayers.resolve(server.aide, NickedPlayer.REAL).join().orElseThrow());
            assertEquals(server.byNick(), WhitelistPlayers.resolve(server.aide, NickedPlayer.NICK).join().orElseThrow());
        }
    }

    /** Mojang would answer with a stranger who really has that name. */
    @Test
    void theNickOfSomebodyWhoLeftIsNobodysAccount() {
        try (NickedPlayer server = new NickedPlayer()) {
            server.left();

            assertEquals(Optional.empty(), WhitelistPlayers.resolve(server.lead, NickedPlayer.NICK).join());
            server.bukkit.verify(() -> Bukkit.createProfile(anyString()), never());
            assertEquals(Optional.of(NickedPlayer.REAL), WhitelistPlayers.behind(server.lead, NickedPlayer.NICK));
            assertEquals(Optional.empty(), WhitelistPlayers.behind(server.aide, NickedPlayer.NICK));
            assertEquals(Optional.empty(), WhitelistPlayers.behind(server.lead, "Steve"));
        }
    }

    private List<String> names(String typed) {
        return WhitelistPlayers.matching(known, typed, 50).stream().map(PlayerRef::name).toList();
    }
}
