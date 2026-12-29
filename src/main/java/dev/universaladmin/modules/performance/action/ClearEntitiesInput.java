package dev.universaladmin.modules.performance.action;

import dev.universaladmin.modules.performance.EntityClearFilter.Lasting;
import java.util.Set;
import org.bukkit.entity.EntityType;

/**
 * Input for {@link ClearEntitiesAction}.
 *
 * @param entityTypes the types to remove, before the action's own protected-types safety net is applied - never empty (validated)
 * @param worldName   a single world to limit the clear to, or {@code null} for every currently loaded world
 * @param lasting     what becomes of monsters that would never despawn
 */
public record ClearEntitiesInput(Set<EntityType> entityTypes, String worldName, Lasting lasting) {

    /** By hand: the preview says how many monsters among them would never despawn. */
    public ClearEntitiesInput(Set<EntityType> entityTypes, String worldName) {
        this(entityTypes, worldName, Lasting.REMOVE);
    }
}
