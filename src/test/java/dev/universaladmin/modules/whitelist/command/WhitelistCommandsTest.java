package dev.universaladmin.modules.whitelist.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.modules.whitelist.WhitelistMemberView;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Whom {@code /admin whitelist remove} takes off: the wrong one keeps their access, or loses it. */
class WhitelistCommandsTest {

    private final NickedPlayer server = new NickedPlayer();
    private final WhitelistMemberView nicked = member(server.id, NickedPlayer.REAL);
    private final WhitelistMemberView namesake = member(UUID.randomUUID(), NickedPlayer.NICK);

    @AfterEach
    void close() {
        server.close();
    }

    private static WhitelistMemberView member(UUID id, String name) {
        return new WhitelistMemberView(id, name, false, Optional.empty());
    }

    private static Optional<WhitelistMemberView> listed(String name, WhitelistMemberView... members) {
        return WhitelistCommands.Whitelist.listed(List.of(members), name);
    }

    @Test
    void theAccountOfThatNameComesBeforeWhoeverHasItAsANick() {
        assertEquals(Optional.of(namesake), listed("thistle", nicked, namesake));
        assertEquals(Optional.of(namesake), listed("Thistle", namesake, nicked));
        assertEquals(Optional.of(nicked), listed("Juniper_V", nicked, namesake));
        assertEquals(Optional.of(nicked), listed(server.id.toString(), namesake, nicked));
    }

    @Test
    void withoutOneTheNickIsWhoIsMeant() {
        assertEquals(Optional.of(nicked), listed("thistle", nicked));
        server.left();
        assertEquals(Optional.of(nicked), listed("thistle", nicked));
        assertEquals(Optional.empty(), listed("Steve", nicked, namesake));
    }
}
