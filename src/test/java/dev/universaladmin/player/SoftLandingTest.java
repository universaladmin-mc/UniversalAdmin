package dev.universaladmin.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;

/** One fall without damage for whom UniversalAdmin took the flight in the air. */
class SoftLandingTest {

    private final Player player = mock(Player.class);
    private Long mark;
    private boolean flying = true;

    SoftLandingTest() {
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(player.getPersistentDataContainer()).thenReturn(data);
        when(data.get(SoftLanding.KEY, PersistentDataType.LONG)).thenAnswer(call -> mark);
        when(data.has(SoftLanding.KEY, PersistentDataType.LONG)).thenAnswer(call -> mark != null);
        doAnswer(call -> mark = call.getArgument(2)).when(data).set(eq(SoftLanding.KEY), any(), anyLong());
        doAnswer(call -> mark = null).when(data).remove(SoftLanding.KEY);
        when(player.isFlying()).thenAnswer(call -> flying);
        doAnswer(call -> flying = call.getArgument(0)).when(player).setFlying(anyBoolean());
    }

    @Test
    void theFallAfterLosingFlightDoesNoDamageOnce() {
        SoftLanding.after(player, () -> player.setFlying(false));

        verify(player).setFallDistance(0);
        assertTrue(damaged(DamageCause.FALL, Duration.ofSeconds(8)));
        assertFalse(damaged(DamageCause.FALL, Duration.ofSeconds(9)));
    }

    @Test
    void whoKeepsFlyingOrStoodOnTheGroundGetsNothing() {
        SoftLanding.after(player, () -> { });
        assertEquals(null, mark);

        flying = false;
        SoftLanding.after(player, () -> player.setFlying(false));
        assertEquals(null, mark);
        assertFalse(damaged(DamageCause.FALL, Duration.ZERO));
    }

    @Test
    void otherDamageAndALaterFallCountAsUsual() {
        SoftLanding.after(player, () -> player.setFlying(false));

        assertFalse(damaged(DamageCause.LAVA, Duration.ofSeconds(1)));
        assertFalse(damaged(DamageCause.FALL, SoftLanding.TIME.plusSeconds(2)));
        assertEquals(null, mark, "a mark that is too old is gone, not kept for the next fall");
    }

    @Test
    void whoLeftInTheAirLandsSoftlyWhenTheyAreBack() {
        SoftLanding.after(player, () -> player.setFlying(false));

        join(Duration.ofHours(5), 40, false);
        assertTrue(damaged(DamageCause.FALL, Duration.ofHours(5).plusSeconds(6)));

        SoftLanding.after(player, () -> player.setFlying(false));
        join(Duration.ofHours(6), 0, true);
        assertEquals(null, mark, "already on the ground");
    }

    /** "On the ground" is saved with the player as their client said it last - or as the game's /tp did, wherever it led. */
    @Test
    void whoLeftInTheAirLandsSoftlyAlsoWhenTheyAreSavedAsOnTheGround() {
        SoftLanding.after(player, () -> player.setFlying(false));

        join(Duration.ofHours(5), 40, true);
        assertTrue(damaged(DamageCause.FALL, Duration.ofHours(5).plusSeconds(6)));

        SoftLanding.after(player, () -> player.setFlying(false));
        join(Duration.ofHours(6), 0, false);
        assertEquals(null, mark, "on the ground, whatever is saved");
    }

    @Test
    void whoLandedOnTheirOwnDoesNotKeepItForAnotherDay() {
        SoftLanding.after(player, () -> player.setFlying(false));
        quit(Duration.ofSeconds(5));
        assertTrue(mark != null, "still falling");

        quit(Duration.ofMinutes(10));
        assertEquals(null, mark);
    }

    private void quit(Duration later) {
        PlayerQuitEvent event = mock(PlayerQuitEvent.class);
        when(event.getPlayer()).thenReturn(player);
        listener(later).onQuit(event);
    }

    /** Joins {@code height} blocks above the only block around, with {@code savedOnGround} in the player's file. */
    private void join(Duration later, double height, boolean savedOnGround) {
        BoundingBox block = new BoundingBox(0, 0, 0, 1, 1, 1);
        when(((Entity) player).isOnGround()).thenReturn(savedOnGround);
        when(player.getBoundingBox()).thenReturn(new BoundingBox(0.2, 1 + height, 0.2, 0.8, 2.8 + height, 0.8));
        doAnswer(call -> call.<BoundingBox>getArgument(0).overlaps(block)).when(player).wouldCollideUsing(any());
        PlayerJoinEvent event = mock(PlayerJoinEvent.class);
        when(event.getPlayer()).thenReturn(player);
        listener(later).onJoin(event);
    }

    private boolean damaged(DamageCause cause, Duration later) {
        EntityDamageEvent event = mock(EntityDamageEvent.class);
        when(event.getEntity()).thenReturn(player);
        when(event.getCause()).thenReturn(cause);
        boolean[] cancelled = new boolean[1];
        doAnswer(call -> cancelled[0] = call.getArgument(0)).when(event).setCancelled(anyBoolean());
        listener(later).onFall(event);
        return cancelled[0];
    }

    private static SoftLanding listener(Duration later) {
        return new SoftLanding(Clock.fixed(Instant.now().plus(later), ZoneOffset.UTC));
    }
}
