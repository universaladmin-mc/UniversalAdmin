package dev.universaladmin.modules.performance;

import com.destroystokyo.paper.loottable.LootableInventory;
import io.papermc.paper.entity.Leashable;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.ChestedHorse;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Vehicle;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * The one place "is this entity safe to remove" is decided - shared by
 * {@link PerformanceSamplingService#previewClear} (preview count) and
 * {@link dev.universaladmin.modules.performance.action.ClearEntitiesAction}
 * (the actual removal), so a preview shown to a player can never drift from
 * what the action then does.
 *
 * <p>See docs/development/architecture-rules.md's "Entity Clear" requirements: never all entities
 * indiscriminately, never players, dangerous/valuable types excluded by
 * default. Beyond the configured {@code protected-types} list
 * ({@link PerformanceSettings#ENTITY_CLEAR_PROTECTED_TYPES}), this also
 * always protects what plainly belongs to somebody: named, tamed, and
 * leashed entities, whatever a player rides or has put a saddle, a harness,
 * armour or a chest on, a chest boat or minecart with items in it, a boat or minecart with anybody in it, the
 * monster somebody put there for a farm, a zombie villager somebody is
 * curing, items on display that nobody can pick up, and another plugin's
 * NPCs - a config typo should not be the only thing standing between a
 * lag-cleanup click and someone's named pet. What becomes of other monsters
 * that would never despawn is a question of who is looking: {@link Lasting}.
 */
public final class EntityClearFilter {

    /**
     * Types nothing spawns by itself: holograms, click areas and markers of
     * plugins and data packs, end crystals, and the knot a lead hangs on.
     * "Everything" does not mean them - they never cause lag and never come
     * back - but each can still be cleared as a type of its own. By name,
     * because the oldest supported Minecraft version does not have them all.
     */
    private static final Set<String> PLACED_ON_PURPOSE = Set.of(
            "BLOCK_DISPLAY", "ITEM_DISPLAY", "TEXT_DISPLAY", "INTERACTION", "MARKER", "MANNEQUIN", "END_CRYSTAL", "LEASH_KNOT");

    /** What to do with monsters that never despawn: bred, placed by a plugin or a map, or holding something they picked up. */
    public enum Lasting {
        /** They go like all others. In a farm, zombies with rotten flesh in their hands are exactly what piles up. */
        REMOVE,
        /** They stay: nobody looks before a scheduled clean-up, and none of them comes back. */
        KEEP,
        /** They stay, except those that only picked something up. */
        REMOVE_HOLDERS
    }

    /** What an equipment slot says a monster picked up by itself: it drops for certain. What it spawned with has a small chance. */
    private static final float DROPS_FOR_CERTAIN = 1f;
    private static final List<EquipmentSlot> SLOTS = List.of(
            EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private static final List<EquipmentSlot> PUT_ON = List.of(EquipmentSlot.SADDLE, EquipmentSlot.BODY);

    /** The metadata key plugins with NPCs mark them with (Citizens and others). */
    private static final String NPC_METADATA = "NPC";
    /** The pickup delay that never runs out - what shop plugins give the items they show. */
    private static final int NEVER_PICKED_UP = Short.MAX_VALUE;

    private EntityClearFilter() {
    }

    /** The types "clear all" means - before the configured protected ones are taken out. */
    public static Set<EntityType> everything() {
        Set<EntityType> types = EnumSet.allOf(EntityType.class);
        types.removeIf(type -> type == EntityType.PLAYER || type == EntityType.UNKNOWN || PLACED_ON_PURPOSE.contains(type.name()));
        return types;
    }

    /** Whether {@code types} is what {@link #everything()} selects - worth one word instead of a list of 140 names. */
    public static boolean isEverything(Set<EntityType> types) {
        return types.containsAll(everything());
    }

    /** Whether {@code type} moves or falls - unlike a painting or a hologram, of which hundreds in one place cost nothing. */
    static boolean moves(EntityType type) {
        Class<? extends Entity> kind = type.getEntityClass();
        return kind != null && !PLACED_ON_PURPOSE.contains(type.name()) && !Hanging.class.isAssignableFrom(kind)
                && !ArmorStand.class.isAssignableFrom(kind);
    }

    /** For staff who saw the preview: {@link Lasting#REMOVE}. */
    public static boolean isClearable(Entity entity, Set<EntityType> targetTypes) {
        return isClearable(entity, targetTypes, Lasting.REMOVE);
    }

    public static boolean isClearable(Entity entity, Set<EntityType> targetTypes, Lasting lasting) {
        if (entity instanceof Player) {
            return false;
        }
        if (!targetTypes.contains(entity.getType())) {
            return false;
        }
        if (entity.customName() != null) {
            return false;
        }
        if (entity instanceof Tameable tameable && tameable.isTamed()) {
            return false;
        }
        if (entity instanceof LivingEntity living && living.isLeashed()) {
            return false;
        }
        // Boats can be on a lead too.
        if (entity instanceof Leashable leashable && leashable.isLeashed()) {
            return false;
        }
        return !entity.hasMetadata(NPC_METADATA) && !carriesPlayer(entity) && !wearsSomething(entity) && !carriesItems(entity) && !staysOnPurpose(entity)
                && !(isLasting(entity) && (lasting == Lasting.KEEP || lasting == Lasting.REMOVE_HOLDERS && !holdsSomethingPickedUp(entity)));
    }

    /**
     * A zombie villager being cured, a monster in a vehicle, and an item that
     * is on display. And a vehicle with anybody in it: that is how players
     * keep and move villagers and animals.
     */
    private static boolean staysOnPurpose(Entity entity) {
        if (entity instanceof ZombieVillager villager && villager.isConverting()) {
            return true;
        }
        if (entity instanceof Item item) {
            return item.getPickupDelay() >= NEVER_PICKED_UP || !item.canPlayerPickup();
        }
        return entity instanceof Enemy ? isInVehicle(entity) : isVehicle(entity) && !entity.getPassengers().isEmpty();
    }

    /** A monster that would never despawn. Animals are no part of this: none of them do. */
    public static boolean isLasting(Entity entity) {
        return entity instanceof Enemy && entity instanceof LivingEntity monster && !monster.getRemoveWhenFarAway();
    }

    private static boolean holdsSomethingPickedUp(Entity entity) {
        EntityEquipment equipment = entity instanceof LivingEntity living ? living.getEquipment() : null;
        return equipment != null && SLOTS.stream().anyMatch(
                slot -> !equipment.getItem(slot).isEmpty() && equipment.getDropChance(slot) >= DROPS_FOR_CERTAIN);
    }

    /** At any height: a baby zombie on a chicken in a minecart. */
    private static boolean isInVehicle(Entity entity) {
        for (Entity below = entity.getVehicle(); below != null; below = below.getVehicle()) {
            if (isVehicle(below)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isVehicle(Entity entity) {
        return entity instanceof Boat || entity instanceof Minecart;
    }

    private static boolean carriesPlayer(Entity entity) {
        for (Entity passenger : entity.getPassengers()) {
            if (passenger instanceof Player || carriesPlayer(passenger)) {
                return true;
            }
        }
        return false;
    }

    /**
     * What only a player puts on an animal: the saddle of a pig or a strider,
     * the harness of a happy ghast, a horse's or a wolf's armour, a llama's
     * carpet, a donkey's chest. Not the armour of a monster, which it may
     * have spawned with.
     */
    private static boolean wearsSomething(Entity entity) {
        if (entity instanceof ChestedHorse animal && animal.isCarryingChest()) {
            return true;
        }
        EntityEquipment equipment = entity instanceof LivingEntity living ? living.getEquipment() : null;
        return equipment != null && PUT_ON.stream().map(equipment::getItem).anyMatch(item -> item != null && !item.isEmpty());
    }

    /** Chest and hopper minecarts, chest boats, donkeys - and a mineshaft's chest nobody has opened yet. */
    private static boolean carriesItems(Entity entity) {
        if (entity instanceof LootableInventory loot && loot.hasLootTable()) {
            return true;
        }
        if (!(entity instanceof Vehicle) || !(entity instanceof InventoryHolder holder)) {
            return false;
        }
        Inventory inventory = holder.getInventory();
        return inventory != null && !inventory.isEmpty();
    }

    /** Resolves {@link PerformanceSettings#ENTITY_CLEAR_PROTECTED_TYPES}, skipping and logging any name that is no longer a valid {@link EntityType}. */
    public static Set<EntityType> resolveProtectedTypes(List<String> configuredNames, Logger logger) {
        Set<EntityType> protectedTypes = EnumSet.noneOf(EntityType.class);
        for (String name : configuredNames) {
            try {
                protectedTypes.add(EntityType.valueOf(name.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                logger.log(Level.WARNING, () -> "performance.entity-clear.protected-types: '" + name + "' is not a known entity type, ignoring it");
            }
        }
        return protectedTypes;
    }

    /** {@code requested} with every {@link PerformanceSettings#ENTITY_CLEAR_PROTECTED_TYPES} entry removed - the effective, safety-net-applied target set. */
    public static Set<EntityType> effectiveTargets(Set<EntityType> requested, Set<EntityType> protectedTypes) {
        Set<EntityType> effective = EnumSet.noneOf(EntityType.class);
        effective.addAll(requested);
        effective.removeAll(protectedTypes);
        return effective;
    }
}
