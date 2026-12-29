package dev.universaladmin.modules.performance;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.bukkit.entity.Ambient;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.WaterMob;

/**
 * What can be cleared away with one click. Separate buttons, because the
 * three differ in what they cost: items were lost anyway, monsters come back
 * by themselves, animals are somebody's farm. What {@link EntityClearFilter}
 * protects stays in every group.
 */
public enum EntityGroup {

    /** What lies on the ground. */
    ITEMS,
    /** Monsters that spawn again. */
    MONSTERS,
    /** Animals, fish and bats. */
    ANIMALS,
    /** What is left of a ride. Those with a chest or a hopper are part of a machine. */
    MINECARTS,
    /** The four above. */
    ALL;

    /** Bosses, monsters that belong to a structure, and somebody's future villager: once removed, they are gone for good. */
    private static final Set<EntityType> NEVER_BACK = EnumSet.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.ELDER_GUARDIAN,
            EntityType.SHULKER, EntityType.PIGLIN_BRUTE, EntityType.EVOKER, EntityType.VINDICATOR,
            EntityType.ZOMBIE_VILLAGER);

    /** Part of the keys of its texts, and what the audit log's summary says. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Set<EntityType> types() {
        Set<EntityType> types = EnumSet.noneOf(EntityType.class);
        for (EntityType type : EntityType.values()) {
            if (contains(type)) {
                types.add(type);
            }
        }
        return types;
    }

    private boolean contains(EntityType type) {
        return switch (this) {
            case ITEMS -> type == EntityType.ITEM;
            case MONSTERS -> is(type, Enemy.class) && !NEVER_BACK.contains(type);
            case ANIMALS -> (is(type, Animals.class) || is(type, WaterMob.class) || is(type, Ambient.class)) && !is(type, Enemy.class);
            case MINECARTS -> type == EntityType.MINECART;
            case ALL -> ITEMS.contains(type) || MONSTERS.contains(type) || ANIMALS.contains(type) || MINECARTS.contains(type);
        };
    }

    private static boolean is(EntityType type, Class<? extends Entity> kind) {
        return type.getEntityClass() != null && kind.isAssignableFrom(type.getEntityClass());
    }

    /** The group that means exactly {@code types} - it has a name, 80 types have none. */
    public static Optional<EntityGroup> of(Set<EntityType> types) {
        for (EntityGroup group : values()) {
            if (group.types().equals(types)) {
                return Optional.of(group);
            }
        }
        return Optional.empty();
    }
}
