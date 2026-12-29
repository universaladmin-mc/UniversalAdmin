package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import java.util.Locale;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Difficulty;

public final class SetWorldDifficultyAction implements Action<SetWorldDifficultyInput, WorldChange> {

    public static final ActionId ID = WorldActionIds.SET_DIFFICULTY;

    private final TaskScheduler scheduler;

    public SetWorldDifficultyAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<WorldChange>> execute(ActionContext context, SetWorldDifficultyInput input) {
        return WorldActionSupport.change(scheduler, input.worldName(), world -> {
            Difficulty before = world.getDifficulty();
            world.setDifficulty(input.difficulty());
            return ActionResult.success(
                    new WorldChange(world.getName(), null, before == null ? null : before.name(), input.difficulty().name()), MessageKey.of("worlds.result.difficulty-set"),
                    world.getName(), MessageKey.of("worlds.difficulty." + input.difficulty().name().toLowerCase(Locale.ROOT)));
        });
    }
}
