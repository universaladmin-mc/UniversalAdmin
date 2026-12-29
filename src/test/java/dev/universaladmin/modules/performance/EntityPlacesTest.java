package dev.universaladmin.modules.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

class EntityPlacesTest {

    private final List<EntityPlaces.Spot> spots = new ArrayList<>();

    @Test
    void theFullestPlaceComesFirstWithWhatItIs() {
        put(17, "world_nether", EntityType.STRIDER, 120, 64, -30);
        put(3, "world_nether", EntityType.GHAST, 125, 90, -25);
        put(12, "world", EntityType.COW, 5, 70, 5);

        List<EntityPlaces.Place> places = EntityPlaces.most(spots, 10);

        assertEquals(2, places.size());
        EntityPlaces.Place farm = places.getFirst();
        assertEquals("world_nether", farm.world());
        assertEquals(20, farm.count());
        assertEquals(List.of(new EntityTypeCount(EntityType.STRIDER, 17), new EntityTypeCount(EntityType.GHAST, 3)), farm.types());
        assertEquals(List.of(120, 64, -30), List.of(farm.x(), farm.y(), farm.z()));
        assertEquals("world", places.get(1).world());
    }

    @Test
    void aPlaceIsAChunkOfOneWorldAlsoBelowZero() {
        put(1, "world", EntityType.COW, -1, 64, -1);
        put(1, "world", EntityType.COW, 0, 64, 0);
        put(1, "world_nether", EntityType.COW, 0, 64, 0);

        assertEquals(3, EntityPlaces.most(spots, 10).size());
    }

    @Test
    void oneLandsWhereSomethingStandsIfPossible() {
        spots.add(new EntityPlaces.Spot("world", EntityType.CHICKEN, 1, 90, 1, false));
        spots.add(new EntityPlaces.Spot("world", EntityType.CHICKEN, 2, 64, 2, true));

        assertEquals(64, EntityPlaces.most(spots, 1).getFirst().y());
    }

    @Test
    void onlyAsManyAsAskedForAndNoneIsNoError() {
        for (int chunk = 0; chunk < 50; chunk++) {
            put(1 + chunk % 7, "world", EntityType.ZOMBIE, chunk * 16, 64, 0);
        }

        List<EntityPlaces.Place> places = EntityPlaces.most(spots, 36);
        assertEquals(36, places.size());
        assertEquals(7, places.getFirst().count());
        assertEquals(List.of(), EntityPlaces.most(List.of(), 36));
    }

    /** A gallery of 300 item frames is no reason to look for lag; a villager hall is. */
    @Test
    void onlyWhatMovesIsAReasonToGoThere() {
        for (EntityType type : List.of(EntityType.ITEM_FRAME, EntityType.PAINTING, EntityType.ARMOR_STAND, EntityType.TEXT_DISPLAY, EntityType.UNKNOWN)) {
            assertFalse(EntityClearFilter.moves(type), type.name());
        }
        for (EntityType type : List.of(EntityType.VILLAGER, EntityType.ITEM, EntityType.MINECART, EntityType.COW)) {
            assertTrue(EntityClearFilter.moves(type), type.name());
        }
    }

    private void put(int count, String world, EntityType type, int x, int y, int z) {
        for (int i = 0; i < count; i++) {
            spots.add(new EntityPlaces.Spot(world, type, x, y, z, true));
        }
    }
}
