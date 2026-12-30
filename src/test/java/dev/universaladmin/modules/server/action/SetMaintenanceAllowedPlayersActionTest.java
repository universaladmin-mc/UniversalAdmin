package dev.universaladmin.modules.server.action;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.NickedPlayer;
import org.junit.jupiter.api.Test;

/** Whoever joins is known by the real name: a nick on the list would let nobody in. */
class SetMaintenanceAllowedPlayersActionTest {

    @Test
    void aNickStandsForTheAccountBehindIt() {
        try (NickedPlayer server = new NickedPlayer()) {
            assertEquals(REAL, SetMaintenanceAllowedPlayersAction.account(NICK));
            assertEquals(REAL, SetMaintenanceAllowedPlayersAction.account("thistle"));
            assertEquals(REAL, SetMaintenanceAllowedPlayersAction.account(REAL));

            server.left();
            assertEquals(REAL, SetMaintenanceAllowedPlayersAction.account(NICK), "maintenance has just sent them away");
        }
    }

    @Test
    void everybodyElseIsWhoWasTyped() {
        try (NickedPlayer server = new NickedPlayer()) {
            assertEquals("aide", SetMaintenanceAllowedPlayersAction.account("aide"));
            assertEquals("NeverHere", SetMaintenanceAllowedPlayersAction.account("NeverHere"));
        }
    }
}
