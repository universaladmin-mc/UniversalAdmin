package dev.universaladmin.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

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

    @Test
    void whoeverRunsAnActionIsToldTheNumberTheySee() {
        when(viewer.canSee(guest)).thenReturn(true);
        UUID id = UUID.randomUUID();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(viewer);

            assertEquals(2, Whereabouts.seen(new ActionContext(Actor.player(id, "Mod", permission -> true), Source.GUI), online));
            assertEquals(3, Whereabouts.seen(new ActionContext(Actor.console(), Source.COMMAND), online));
        }
    }
}
