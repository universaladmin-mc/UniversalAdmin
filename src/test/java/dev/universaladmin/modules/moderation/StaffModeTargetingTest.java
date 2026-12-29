package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** The staff member stands at 0, 0, 0 and looks along z. */
class StaffModeTargetingTest {

    private static final double EYES = 1.62;
    private static final double STANDING = 1.8;
    private static final double SNEAKING = 1.5;
    private static final Vector EYE = new Vector(0, EYES, 0);

    private record Body(String name, BoundingBox box) {
    }

    @Test
    void theChestOfSomebodyNearIsNotTheHeadOfSomebodyBehind() {
        // What went wrong before: the head of the far one is closer to the crosshair than that of the near one.
        assertEquals("near", lookingAt(0, 1.0, 4, standing("near", 0, 4), body("far, further down", 0.4, -1, 18, STANDING)));
        assertEquals("near", lookingAt(0.28, 1.5, 4, standing("near", 0, 4), standing("far", 1.2, 18)));
    }

    @Test
    void ofTwoBehindEachOtherItIsTheNearerOne() {
        assertEquals("near", lookingAt(0, EYES, 10, standing("near", 0, 10), standing("far", 0, 11)));
        assertEquals("near", lookingAt(0.2, 0.9, 10, standing("near", 0, 10), standing("middle", 0.2, 12), standing("far", 0.3, 14)));
    }

    @Test
    void feetAndHairBelongToTheBody() {
        assertEquals("near", lookingAt(0, 0.05, 4, standing("near", 0, 4), standing("far", 0, 5)));
        assertEquals("near", lookingAt(0, 1.75, 4, standing("near", 0, 4), standing("far", 0, 5)));
    }

    @Test
    void pastTheShoulderItIsWhoeverStandsThere() {
        assertEquals("far", lookingAt(0.6, 1.2, 4, standing("near", 0, 4), standing("far", 1.5, 10)));
    }

    @Test
    void overTheHeadOfSomebodySneakingItIsTheOneBehind() {
        assertEquals("behind", lookingAt(0, 1.6, 4, body("near", 0, 0, 4, SNEAKING), standing("behind", 0, 6)));
        assertEquals("near", lookingAt(0, 1.6, 4, standing("near", 0, 4), standing("behind", 0, 6)));
        assertEquals("near", lookingAt(0, 1.4, 4, body("near", 0, 0, 4, SNEAKING), standing("behind", 0, 6)));
    }

    @Test
    void somebodyInTheSamePlaceIsHitWhereverOneLooks() {
        assertEquals("here", lookingAt(3, 1, 3, standing("here", 0.1, 0.1), standing("there", 3, 3)));
        assertEquals("face to face", lookingAt(0, 0.4, 0.6, standing("face to face", 0, 0.6), standing("far", 0, 5)));
    }

    @Test
    void farAwayTheCrosshairMayBeALittleBeside() {
        assertEquals("far", lookingAt(2, 1.6, 100, standing("far", 0, 100)));
        assertEquals("far", lookingAt(0, 4, 100, standing("far", 0, 100)));
        assertNull(lookingAt(6, 1.6, 100, standing("far", 0, 100)));
        // The same distance beside somebody near is somewhere else.
        assertNull(lookingAt(2, 1.6, 10, standing("near", 0, 10)));
        assertNull(lookingAt(0.6, 1.2, 4, standing("near", 0, 4)));
    }

    @Test
    void besideSeveralItIsTheOneClosestToTheCrosshair() {
        assertEquals("closer", lookingAt(0, 1.6, 100, standing("off", 2.5, 100), standing("closer", -1.5, 100), standing("off too", 3, 90)));
    }

    @Test
    void whoeverIsHitComesBeforeSomebodyNearerButBeside() {
        assertEquals("hit", lookingAt(0, 1.2, 60, standing("beside", 0.8, 40), standing("hit", 0, 60)));
    }

    @Test
    void nobodyBehindOneselfAndNobodyIfNobodyIsThere() {
        assertNull(lookingAt(0, 1, 10, standing("behind me", 0, -3), standing("just behind me", 0, -0.5)));
        assertNull(lookingAt(0, 1, 10));
    }

    @Test
    void straightDownFromAbove() {
        Vector above = new Vector(0, 40, 0);
        List<Body> bodies = List.of(standing("below", 0.1, 0.1), standing("next to them", 1.5, 0));
        assertEquals("below", StaffModeTargeting.inCrosshair(above, new Vector(0, -1, 0), bodies, Body::box).orElseThrow().name());
    }

    @Test
    void neitherAWallNorTheOneNobodyMaySeeIsInTheWay() {
        World world = mock(World.class);
        when(world.rayTraceBlocks(any(), any(), anyDouble())).thenThrow(new AssertionError("walls do not count"));
        Player staff = player(world, 0, 0);
        Player vanished = player(world, 0, 3);
        Player elsewhere = player(mock(World.class), 0, 4);
        Player target = player(world, 0, 20);
        Player tooFar = player(world, 0, 60);
        for (Player seen : List.of(elsewhere, target, tooFar)) {
            when(staff.canSee(seen)).thenReturn(true);
        }
        assertEquals(target, targeted(staff, 50, staff, vanished, elsewhere, target, tooFar));
        assertNull(targeted(staff, 50, staff, vanished, elsewhere, tooFar));
        assertEquals(tooFar, targeted(staff, 100, staff, vanished, elsewhere, tooFar));
        when(staff.canSee(vanished)).thenReturn(true);
        assertEquals(vanished, targeted(staff, 50, staff, vanished, elsewhere, target, tooFar));
    }

    /** Who is in the crosshair when it is on that point - in whatever order the server knows them. */
    private static String lookingAt(double x, double y, double z, Body... bodies) {
        Vector direction = new Vector(x, y, z).subtract(EYE);
        List<Body> order = new ArrayList<>(List.of(bodies));
        String found = nameOf(direction, order);
        for (int turn = 0; turn < 2; turn++) {
            Collections.reverse(order);
            assertEquals(found, nameOf(direction, order), "depends on the order");
            Collections.rotate(order, 1);
            assertEquals(found, nameOf(direction, order), "depends on the order");
        }
        return found;
    }

    private static String nameOf(Vector direction, List<Body> bodies) {
        return StaffModeTargeting.inCrosshair(EYE, direction, bodies, Body::box).map(Body::name).orElse(null);
    }

    private static Body standing(String name, double x, double z) {
        return body(name, x, 0, z, STANDING);
    }

    private static Body body(String name, double x, double y, double z, double height) {
        return new Body(name, new BoundingBox(x - 0.3, y, z - 0.3, x + 0.3, y + height, z + 0.3));
    }

    private static Player targeted(Player staff, double range, Player... online) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(online));
            return StaffModeTargeting.targetedPlayer(staff, range);
        }
    }

    private static Player player(World world, double x, double z) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getWorld()).thenReturn(world);
        when(player.getEyeLocation()).thenReturn(new Location(world, x, EYES, z, 0, 1));
        when(player.getBoundingBox()).thenReturn(standing("", x, z).box());
        return player;
    }
}
