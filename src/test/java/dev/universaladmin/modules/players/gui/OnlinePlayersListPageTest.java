package dev.universaladmin.modules.players.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.gui.GuiSession;
import dev.universaladmin.gui.GuiSessionManager;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OnlinePlayersListPageTest {

    @Test
    void afterTheLastFilterComesAllAgain() {
        GuiSession session = new GuiSessionManager().sessionFor(UUID.randomUUID());

        OnlinePlayersListPage.setFilter(session, "world", "world_nether");
        assertEquals(Optional.of("world_nether"), session.attribute("world"));

        OnlinePlayersListPage.setFilter(session, "world", null);
        assertTrue(session.attribute("world").isEmpty());
    }
}
