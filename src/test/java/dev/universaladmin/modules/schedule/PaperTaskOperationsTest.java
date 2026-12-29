package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class PaperTaskOperationsTest {

    /** Nobody looks before a scheduled clean-up: what does not come back by itself must not be in any group. */
    @ParameterizedTest
    @EnumSource(TaskAction.EntityGroup.class)
    void aCleanUpNeverTakesWhatDoesNotComeBack(TaskAction.EntityGroup group) {
        Set<EntityType> types = PaperTaskOperations.types(group);

        for (EntityType kept : Set.of(EntityType.PLAYER, EntityType.COW, EntityType.VILLAGER, EntityType.HORSE, EntityType.CHEST_MINECART,
                EntityType.OAK_BOAT, EntityType.ARMOR_STAND, EntityType.ITEM_FRAME, EntityType.TEXT_DISPLAY, EntityType.INTERACTION,
                EntityType.TRIDENT, EntityType.WITHER, EntityType.ENDER_DRAGON, EntityType.SHULKER, EntityType.ELDER_GUARDIAN)) {
            assertFalse(types.contains(kept), group + " takes " + kept);
        }
    }

    @Test
    void theGroupsHoldWhatTheySay() {
        assertEquals(Set.of(EntityType.ITEM), PaperTaskOperations.types(TaskAction.EntityGroup.ITEMS));
        assertTrue(PaperTaskOperations.types(TaskAction.EntityGroup.HOSTILE)
                .containsAll(Set.of(EntityType.ZOMBIE, EntityType.CREEPER, EntityType.SLIME, EntityType.PHANTOM)));
        assertTrue(PaperTaskOperations.types(TaskAction.EntityGroup.BOTH)
                .containsAll(Set.of(EntityType.ZOMBIE, EntityType.ITEM, EntityType.EXPERIENCE_ORB, EntityType.ARROW)));
    }
}
