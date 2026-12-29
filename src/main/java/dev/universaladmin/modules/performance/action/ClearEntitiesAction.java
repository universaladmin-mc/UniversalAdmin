package dev.universaladmin.modules.performance.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.GameNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.performance.EntityClearFilter;
import dev.universaladmin.modules.performance.PerformanceSettings;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

/**
 * Removes non-player entities matching a caller-selected filter - the one
 * mutating operation of the Performance module. Deliberately narrow, per
 * docs/development/architecture-rules.md's "Entity Clear" rules: never all entities regardless of filter
 * (an empty/all-protected selection is rejected, not silently widened),
 * never players (hard-coded in {@link EntityClearFilter}, not just a GUI
 * convention), and the configured
 * {@link PerformanceSettings#ENTITY_CLEAR_PROTECTED_TYPES} are stripped from
 * the requested types before anything runs - a caller cannot opt back into
 * removing a protected type by asking for it directly.
 *
 * <p>Preview counts shown before confirmation come from
 * {@link dev.universaladmin.modules.performance.PerformanceSamplingService#previewClear},
 * which applies the exact same {@link EntityClearFilter} - so what a player
 * confirms is what actually happens.
 */
public final class ClearEntitiesAction implements Action<ClearEntitiesInput, Integer> {

    public static final ActionId ID = ActionId.core("performance.clear-entities");

    private final TaskScheduler scheduler;
    private final SettingsService settings;
    private final Logger logger;
    private final Runnable afterClear;

    /** @param afterClear runs on the main thread once something was removed - the cached counts are wrong then, for up to 10 minutes */
    public ClearEntitiesAction(TaskScheduler scheduler, SettingsService settings, Logger logger, Runnable afterClear) {
        this.scheduler = scheduler;
        this.settings = settings;
        this.logger = logger;
        this.afterClear = afterClear;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Integer>> execute(ActionContext context, ClearEntitiesInput input) {
        Set<EntityType> protectedTypes = EntityClearFilter.resolveProtectedTypes(
                settings.get(PerformanceSettings.ENTITY_CLEAR_PROTECTED_TYPES), logger);
        Set<EntityType> effectiveTargets = EntityClearFilter.effectiveTargets(input.entityTypes(), protectedTypes);
        if (effectiveTargets.isEmpty()) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    ActionResult.FailureReason.VALIDATION, MessageKey.of("performance.action.no-clearable-types")));
        }

        CompletableFuture<ActionResult<Integer>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            try {
                future.complete(runOnMainThread(input, effectiveTargets));
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    private ActionResult<Integer> runOnMainThread(ClearEntitiesInput input, Set<EntityType> effectiveTargets) {
        String worldName = input.worldName();
        List<World> targetWorlds;
        if (worldName == null) {
            targetWorlds = Bukkit.getWorlds();
        } else {
            World world = Bukkit.getWorld(worldName);
            if (world == null) {
                return ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of("performance.action.world-not-found"));
            }
            targetWorlds = List.of(world);
        }

        int removed = 0;
        Set<EntityType> removedTypes = EnumSet.noneOf(EntityType.class);
        for (World world : targetWorlds) {
            for (Entity entity : world.getEntities()) {
                if (EntityClearFilter.isClearable(entity, effectiveTargets, input.lasting())) {
                    entity.remove();
                    removed++;
                    removedTypes.add(entity.getType());
                }
            }
        }
        if (removed > 0) {
            afterClear.run();
        }
        // What was there, not everything that was asked for - "all" asks for more than a hundred types.
        String types = removedTypes.isEmpty() ? "-" : removedTypes.stream().map(type -> GameNames.arg(GameNames.entity(type)).toString())
                .collect(Collectors.joining(", "));
        return new ActionResult.Success<>(removed, Map.of("removed", removed), MessageKey.of("performance.result.entities-cleared"),
                List.of(Integer.toString(removed), MessageService.markup(types),
                        worldName == null ? MessageKey.of("performance.result.all-worlds") : worldName));
    }
}
