package dev.universaladmin.modules.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

class EntityGroupTest {

    @Test
    void eachKindIsWhereOneWouldLookForIt() {
        assertEquals(Set.of(EntityType.ITEM), EntityGroup.ITEMS.types());
        assertTrue(EntityGroup.MONSTERS.types().containsAll(List.of(EntityType.ZOMBIE, EntityType.CREEPER, EntityType.GHAST, EntityType.PHANTOM,
                EntityType.SLIME, EntityType.HOGLIN)));
        assertTrue(EntityGroup.ANIMALS.types().containsAll(List.of(EntityType.COW, EntityType.CHICKEN, EntityType.COD, EntityType.SQUID,
                EntityType.BAT, EntityType.STRIDER)));
        assertEquals(Set.of(EntityType.MINECART), EntityGroup.MINECARTS.types());
    }

    /** What nobody clears by accident: it does not come back, or somebody built or placed it. */
    @Test
    void theMenuDoesNotOfferWhatIsGoneForGood() {
        for (EntityType type : List.of(EntityType.PLAYER, EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.ELDER_GUARDIAN, EntityType.SHULKER,
                EntityType.ZOMBIE_VILLAGER,
                EntityType.VILLAGER, EntityType.WANDERING_TRADER, EntityType.IRON_GOLEM, EntityType.SNOW_GOLEM, EntityType.ALLAY,
                EntityType.ARMOR_STAND, EntityType.ITEM_FRAME, EntityType.PAINTING, EntityType.TEXT_DISPLAY, EntityType.END_CRYSTAL,
                EntityType.CHEST_MINECART, EntityType.HOPPER_MINECART, EntityType.OAK_BOAT)) {
            assertFalse(EntityGroup.ALL.types().contains(type), type.name());
        }
    }

    @Test
    void theFourGroupsAreAllOfItAndShareNothing() {
        Set<EntityType> together = EnumSet.noneOf(EntityType.class);
        int count = 0;
        for (EntityGroup group : EntityGroup.values()) {
            if (group != EntityGroup.ALL) {
                together.addAll(group.types());
                count += group.types().size();
            }
        }
        assertEquals(EntityGroup.ALL.types(), together);
        assertEquals(count, together.size());
    }

    @Test
    void aGroupIsRecognisedByItsTypes() {
        assertEquals(Optional.of(EntityGroup.ANIMALS), EntityGroup.of(EntityGroup.ANIMALS.types()));
        assertEquals(Optional.of(EntityGroup.ITEMS), EntityGroup.of(Set.of(EntityType.ITEM)));
        assertEquals(Optional.empty(), EntityGroup.of(Set.of(EntityType.COW)));
        assertEquals(Optional.empty(), EntityGroup.of(EntityClearFilter.everything()));
    }

    @Test
    void everyGroupHasItsTexts() {
        for (String language : List.of("en_US", "de_DE")) {
            MessageService messages = RealMessages.load(language);
            for (EntityGroup group : EntityGroup.values()) {
                for (String text : List.of("name", "ask", "lore", "stays")) {
                    assertTrue(messages.has(MessageKey.of("performance.gui.entities.group." + group.id() + "." + text)), language + " " + group + " " + text);
                }
                assertTrue(messages.has(MessageKey.of("performance.audit.group." + group.id())), language + " " + group);
            }
        }
    }
}
