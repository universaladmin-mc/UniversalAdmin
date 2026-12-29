package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import java.util.Locale;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;

public final class SetWorldDifficultyAction implements Action<SetWorldDifficultyInput, Void> {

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
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, SetWorldDifficultyInput input) {
        return WorldActionSupport.change(scheduler, input.worldName(), world -> {
            world.setDifficulty(input.difficulty());
            return ActionResult.success(null, MessageKey.of("worlds.result.difficulty-set"),
                    world.getName(), MessageKey.of("worlds.difficulty." + input.difficulty().name().toLowerCase(Locale.ROOT)));
        });
    }
}
