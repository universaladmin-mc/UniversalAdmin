package dev.universaladmin.modules.worlds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

class WorldInfoServiceTest {

    private final World world = mock(World.class, RETURNS_DEEP_STUBS);
    private final Player viewer = mock(Player.class);
    private final Player guest = mock(Player.class);
    private final Player vanished = mock(Player.class);
    private final WorldInfoService worlds = new WorldInfoService();

    WorldInfoServiceTest() {
        when(world.getPlayers()).thenReturn(List.of(viewer, guest, vanished));
        // Three players and seven cows.
        when(world.getEntityCount()).thenReturn(10);
        when(viewer.canSee(guest)).thenReturn(true);
    }

    /** "2 players, 10 entities" beside seven cows says that somebody is there. */
    @Test
    void whoIsVanishedIsInNoNumber() {
        assertNumbers(2, 9, viewer);
    }

    @Test
    void whoMaySeeThemCountsEverybody() {
        when(viewer.canSee(vanished)).thenReturn(true);

        assertNumbers(3, 10, viewer);
        assertNumbers(3, 10, mock(ConsoleCommandSender.class));
    }

    private void assertNumbers(int players, int entities, CommandSender reader) {
        WorldSummary summary = worlds.summary(world, reader);
        assertEquals(List.of(players, entities), List.of(summary.players(), summary.entities()));
        WorldProfileSnapshot profile = worlds.profile(world, false, reader);
        assertEquals(List.of(players, entities), List.of(profile.players(), profile.entities()));
    }
}
