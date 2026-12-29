package dev.universaladmin.modules.whitelist.gui;

import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.modules.whitelist.WhitelistMemberView;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WhitelistOnlineTest {

    /** The list has the names of accounts, so "online" next to one of them would say who is behind the nick. */
    @Test
    void nobodyIsOnlineWhomTheReaderMayNotKnowToBe() {
        try (NickedPlayer server = new NickedPlayer()) {
            WhitelistMemberView nicked = new WhitelistMemberView(server.id, REAL, true, Optional.empty());
            WhitelistMemberView lead = new WhitelistMemberView(server.lead.getUniqueId(), "Lead", true, Optional.empty());

            assertFalse(WhitelistGuiActions.online(server.aide, nicked));
            assertTrue(WhitelistGuiActions.online(server.lead, nicked));
            assertTrue(WhitelistGuiActions.online(server.aide, lead));

            when(server.aide.canSee(server.lead)).thenReturn(false);
            assertFalse(WhitelistGuiActions.online(server.aide, lead), "vanished");
        }
    }
}
