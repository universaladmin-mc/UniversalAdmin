package dev.universaladmin.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class WhereaboutsTest {

    private final Player viewer = mock(Player.class);
    private final Player guest = mock(Player.class);
    private final Player vanished = mock(Player.class);
    private final List<Player> online = List.of(viewer, guest, vanished);

    /** "Players: 3" with two in the list told everybody on the team that somebody watches. */
    @Test
    void vanishedStaffAreInTheNumberForThoseWhoSeeThem() {
        when(viewer.canSee(guest)).thenReturn(true);
        assertEquals(2, Whereabouts.seen(viewer, online));

        when(viewer.canSee(vanished)).thenReturn(true);
        assertEquals(3, Whereabouts.seen(viewer, online));
    }

    @Test
    void theConsoleCountsEverybody() {
        assertEquals(3, Whereabouts.seen(mock(CommandSender.class), online));
    }
}
