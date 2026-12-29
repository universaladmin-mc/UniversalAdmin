package dev.universaladmin.modules.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.modules.performance.EntityClearFilter.Lasting;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Donkey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Zombie;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

/**
 * {@link EntityClearFilter} is the safety net behind Entity Clear (docs/development/architecture-rules.md:
 * "niemals pauschal alle Entities", "Players niemals", "gefährliche Entity
 * Types standardmäßig ausgeschlossen") - the one place worth a unit test
 * without a running server, since it's pure decision logic over mocked
 * Bukkit interfaces rather than a live-state read like {@code
 * PerformanceSamplingService} (see docs/development/testing.md).
 */
class EntityClearFilterTest {

    @Test
    void clearsAnEntityOfATargetedTypeWithNoOtherProtection() {
        Entity zombie = plainEntity(EntityType.ZOMBIE);

        assertTrue(EntityClearFilter.isClearable(zombie, Set.of(EntityType.ZOMBIE)));
    }

    @Test
    void neverClearsAPlayerEvenIfItsTypeIsTargeted() {
        Player player = mock(Player.class);
        when(player.getType()).thenReturn(EntityType.PLAYER);

        assertFalse(EntityClearFilter.isClearable(player, Set.of(EntityType.PLAYER)));
    }

    @Test
    void doesNotClearATypeThatWasNotRequested() {
        Entity zombie = plainEntity(EntityType.ZOMBIE);

        assertFalse(EntityClearFilter.isClearable(zombie, Set.of(EntityType.SKELETON)));
    }

    @Test
    void neverClearsANamedEntity() {
        Entity namedZombie = mock(Entity.class);
        when(namedZombie.getType()).thenReturn(EntityType.ZOMBIE);
        when(namedZombie.customName()).thenReturn(Component.text("Fluffy"));

        assertFalse(EntityClearFilter.isClearable(namedZombie, Set.of(EntityType.ZOMBIE)));
    }

    @Test
    void neverClearsATamedEntity() {
        // Tameable extends (transitively) LivingEntity in Bukkit's hierarchy, so a single mock covers both checks.
        Tameable tamedWolf = mock(Tameable.class);
        when(tamedWolf.getType()).thenReturn(EntityType.WOLF);
        when(tamedWolf.isTamed()).thenReturn(true);

        assertFalse(EntityClearFilter.isClearable(tamedWolf, Set.of(EntityType.WOLF)));
    }

    /** Villagers are kept and moved in minecarts and boats - without it they run off. */
    @Test
    void aMinecartWithAVillagerInItStays() {
        Minecart cart = mock(Minecart.class);
        when(cart.getType()).thenReturn(EntityType.MINECART);
        when(cart.getPassengers()).thenReturn(List.of());
        assertTrue(EntityClearFilter.isClearable(cart, Set.of(EntityType.MINECART)));

        when(cart.getPassengers()).thenReturn(List.of(mock(Villager.class)));
        assertFalse(EntityClearFilter.isClearable(cart, Set.of(EntityType.MINECART)));
    }

    @Test
    void neverClearsALeashedEntity() {
        LivingEntity leashedCow = mock(LivingEntity.class);
        when(leashedCow.getType()).thenReturn(EntityType.COW);
        when(leashedCow.isLeashed()).thenReturn(true);

        assertFalse(EntityClearFilter.isClearable(leashedCow, Set.of(EntityType.COW)));
    }

    @Test
    void neverClearsWhatAPlayerRides() {
        Boat boat = mock(Boat.class);
        when(boat.getType()).thenReturn(EntityType.OAK_BOAT);
        assertTrue(EntityClearFilter.isClearable(boat, Set.of(EntityType.OAK_BOAT)));

        when(boat.getPassengers()).thenReturn(List.of(mock(Player.class)));
        assertFalse(EntityClearFilter.isClearable(boat, Set.of(EntityType.OAK_BOAT)));

        // a player on a strider on a boat
        Entity strider = plainEntity(EntityType.STRIDER);
        when(strider.getPassengers()).thenReturn(List.of(mock(Player.class)));
        when(boat.getPassengers()).thenReturn(List.of(strider));
        assertFalse(EntityClearFilter.isClearable(boat, Set.of(EntityType.OAK_BOAT)));
    }

    @Test
    void neverClearsABoatOnALead() {
        Boat boat = mock(Boat.class);
        when(boat.getType()).thenReturn(EntityType.OAK_BOAT);
        when(boat.isLeashed()).thenReturn(true);

        assertFalse(EntityClearFilter.isClearable(boat, Set.of(EntityType.OAK_BOAT)));
    }

    /** Neither named nor tame: somebody rides them all the same. */
    @Test
    void neverClearsAnAnimalWithASaddleOrAHarness() {
        for (EquipmentSlot slot : List.of(EquipmentSlot.SADDLE, EquipmentSlot.BODY)) {
            ItemStack worn = mock(ItemStack.class);
            EntityEquipment equipment = mock(EntityEquipment.class);
            LivingEntity animal = mock(LivingEntity.class);
            when(animal.getType()).thenReturn(EntityType.STRIDER);
            when(animal.getEquipment()).thenReturn(equipment);
            assertTrue(EntityClearFilter.isClearable(animal, Set.of(EntityType.STRIDER)));

            when(equipment.getItem(slot)).thenReturn(worn);
            assertFalse(EntityClearFilter.isClearable(animal, Set.of(EntityType.STRIDER)), slot.toString());
        }
    }

    @Test
    void neverClearsADonkeyWithAChest() {
        Donkey donkey = mock(Donkey.class);
        when(donkey.getType()).thenReturn(EntityType.DONKEY);
        assertTrue(EntityClearFilter.isClearable(donkey, Set.of(EntityType.DONKEY)));

        when(donkey.isCarryingChest()).thenReturn(true);
        assertFalse(EntityClearFilter.isClearable(donkey, Set.of(EntityType.DONKEY)));
    }

    @Test
    void neverClearsAContainerWithItemsInIt() {
        Inventory inventory = mock(Inventory.class);
        StorageMinecart minecart = mock(StorageMinecart.class);
        when(minecart.getType()).thenReturn(EntityType.CHEST_MINECART);
        when(minecart.getInventory()).thenReturn(inventory);
        when(inventory.isEmpty()).thenReturn(false);
        assertFalse(EntityClearFilter.isClearable(minecart, Set.of(EntityType.CHEST_MINECART)));

        when(inventory.isEmpty()).thenReturn(true);
        assertTrue(EntityClearFilter.isClearable(minecart, Set.of(EntityType.CHEST_MINECART)));

        // a mineshaft's, not opened yet: empty, but not without content
        when(minecart.hasLootTable()).thenReturn(true);
        assertFalse(EntityClearFilter.isClearable(minecart, Set.of(EntityType.CHEST_MINECART)));
    }

    @Test
    void neverClearsAnotherPluginsNpc() {
        Entity npc = plainEntity(EntityType.ZOMBIE);
        when(npc.hasMetadata("NPC")).thenReturn(true);

        assertFalse(EntityClearFilter.isClearable(npc, Set.of(EntityType.ZOMBIE)));
    }

    @Test
    void neverClearsAZombieVillagerSomebodyIsCuring() {
        ZombieVillager villager = mock(ZombieVillager.class);
        when(villager.getType()).thenReturn(EntityType.ZOMBIE_VILLAGER);
        when(villager.getRemoveWhenFarAway()).thenReturn(true);
        assertTrue(EntityClearFilter.isClearable(villager, Set.of(EntityType.ZOMBIE_VILLAGER)));

        when(villager.isConverting()).thenReturn(true);
        assertFalse(EntityClearFilter.isClearable(villager, Set.of(EntityType.ZOMBIE_VILLAGER)));
    }

    /** Bred, placed by a plugin or a map: staff saw in the preview that it goes, nobody looks at what the schedule does. */
    @Test
    void aMonsterThatWouldNeverDespawnGoesByHandOnly() {
        Hoglin hoglin = monster(Hoglin.class, EntityType.HOGLIN);
        for (Lasting lasting : Lasting.values()) {
            assertTrue(EntityClearFilter.isClearable(hoglin, Set.of(EntityType.HOGLIN), lasting));
        }

        when(hoglin.getRemoveWhenFarAway()).thenReturn(false);
        assertTrue(EntityClearFilter.isLasting(hoglin));
        assertTrue(EntityClearFilter.isClearable(hoglin, Set.of(EntityType.HOGLIN)));
        assertFalse(EntityClearFilter.isClearable(hoglin, Set.of(EntityType.HOGLIN), Lasting.KEEP));
        assertFalse(EntityClearFilter.isClearable(hoglin, Set.of(EntityType.HOGLIN), Lasting.REMOVE_HOLDERS));

        Cow cow = mock(Cow.class);
        when(cow.getType()).thenReturn(EntityType.COW);
        assertFalse(EntityClearFilter.isLasting(cow));
        assertTrue(EntityClearFilter.isClearable(cow, Set.of(EntityType.COW), Lasting.KEEP), "no animal ever despawns - that says nothing about it");
    }

    /** Rotten flesh in the hand of a zombie: that is what collects in a mob farm. */
    @Test
    void whoeverHoldsSomethingTheyPickedUpCanBeTakenByTheScheduleToo() {
        Zombie zombie = monster(Zombie.class, EntityType.ZOMBIE);
        when(zombie.getRemoveWhenFarAway()).thenReturn(false);
        EntityEquipment equipment = mock(EntityEquipment.class);
        when(zombie.getEquipment()).thenReturn(equipment);
        ItemStack nothing = item(true);
        ItemStack flesh = item(false);
        when(equipment.getItem(any(EquipmentSlot.class))).thenReturn(nothing);
        when(equipment.getItem(EquipmentSlot.HAND)).thenReturn(flesh);
        when(equipment.getDropChance(any(EquipmentSlot.class))).thenReturn(0.085f);
        assertFalse(EntityClearFilter.isClearable(zombie, Set.of(EntityType.ZOMBIE), Lasting.REMOVE_HOLDERS), "it spawned with that");

        when(equipment.getDropChance(EquipmentSlot.HAND)).thenReturn(2f);
        assertTrue(EntityClearFilter.isClearable(zombie, Set.of(EntityType.ZOMBIE), Lasting.REMOVE_HOLDERS));
        assertFalse(EntityClearFilter.isClearable(zombie, Set.of(EntityType.ZOMBIE), Lasting.KEEP));
    }

    /** The zombie of an iron farm. It goes on being there only as long as its boat does. */
    @Test
    void neverClearsAMonsterInAVehicle() {
        Boat boat = mock(Boat.class);
        when(boat.getType()).thenReturn(EntityType.OAK_BOAT);
        Chicken chicken = mock(Chicken.class);
        when(chicken.getType()).thenReturn(EntityType.CHICKEN);
        when(chicken.getVehicle()).thenReturn(boat);
        Zombie zombie = monster(Zombie.class, EntityType.ZOMBIE);
        when(zombie.getVehicle()).thenReturn(chicken);
        assertFalse(EntityClearFilter.isClearable(zombie, Set.of(EntityType.ZOMBIE)));

        when(chicken.getVehicle()).thenReturn(null);
        assertTrue(EntityClearFilter.isClearable(zombie, Set.of(EntityType.ZOMBIE)), "on a chicken alone it is no farm");

        when(boat.getPassengers()).thenReturn(List.of(zombie));
        assertFalse(EntityClearFilter.isClearable(boat, Set.of(EntityType.OAK_BOAT)));
        when(boat.getPassengers()).thenReturn(List.of(chicken));
        assertFalse(EntityClearFilter.isClearable(boat, Set.of(EntityType.OAK_BOAT)), "somebody is moving a chicken");
        when(boat.getPassengers()).thenReturn(List.of());
        assertTrue(EntityClearFilter.isClearable(boat, Set.of(EntityType.OAK_BOAT)));
    }

    @Test
    void neverClearsAnItemNobodyCanPickUp() {
        Item item = mock(Item.class);
        when(item.getType()).thenReturn(EntityType.ITEM);
        when(item.canPlayerPickup()).thenReturn(true);
        when(item.getPickupDelay()).thenReturn(40);
        assertTrue(EntityClearFilter.isClearable(item, Set.of(EntityType.ITEM)));

        when(item.getPickupDelay()).thenReturn((int) Short.MAX_VALUE);
        assertFalse(EntityClearFilter.isClearable(item, Set.of(EntityType.ITEM)));

        when(item.getPickupDelay()).thenReturn(0);
        when(item.canPlayerPickup()).thenReturn(false);
        assertFalse(EntityClearFilter.isClearable(item, Set.of(EntityType.ITEM)));
    }

    @Test
    void everythingLeavesOutWhatSomebodyPlaced() {
        Set<EntityType> everything = EntityClearFilter.everything();

        assertFalse(everything.contains(EntityType.TEXT_DISPLAY));
        assertFalse(everything.contains(EntityType.INTERACTION));
        assertFalse(everything.contains(EntityType.END_CRYSTAL));
        assertFalse(everything.contains(EntityType.PLAYER));
        assertTrue(everything.contains(EntityType.ZOMBIE));
        assertTrue(everything.contains(EntityType.ITEM));
        assertTrue(EntityClearFilter.isEverything(everything));
        assertFalse(EntityClearFilter.isEverything(Set.of(EntityType.ZOMBIE)));
    }

    @Test
    void effectiveTargetsStripsProtectedTypesFromTheRequestedSet() {
        Set<EntityType> requested = Set.of(EntityType.ZOMBIE, EntityType.VILLAGER, EntityType.SKELETON);
        Set<EntityType> protectedTypes = Set.of(EntityType.VILLAGER);

        Set<EntityType> effective = EntityClearFilter.effectiveTargets(requested, protectedTypes);

        assertEquals(Set.of(EntityType.ZOMBIE, EntityType.SKELETON), effective);
    }

    @Test
    void resolveProtectedTypesIgnoresAnUnknownNameInsteadOfThrowing() {
        Set<EntityType> resolved = EntityClearFilter.resolveProtectedTypes(
                List.of("VILLAGER", "NOT_A_REAL_ENTITY_TYPE"), Logger.getLogger("test"));

        assertEquals(Set.of(EntityType.VILLAGER), resolved);
    }

    private static <T extends LivingEntity> T monster(Class<T> kind, EntityType type) {
        T monster = mock(kind);
        when(monster.getType()).thenReturn(type);
        when(monster.getRemoveWhenFarAway()).thenReturn(true);
        return monster;
    }

    private static ItemStack item(boolean empty) {
        ItemStack item = mock(ItemStack.class);
        when(item.isEmpty()).thenReturn(empty);
        return item;
    }

    private Entity plainEntity(EntityType type) {
        Entity entity = mock(Entity.class);
        when(entity.getType()).thenReturn(type);
        return entity;
    }
}
