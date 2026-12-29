package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;

public final class SetWorldTimeAction implements Action<SetWorldTimeInput, Void> {

    public static final ActionId ID = WorldActionIds.SET_TIME;

    private final TaskScheduler scheduler;

    public SetWorldTimeAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, SetWorldTimeInput input) {
        return WorldActionSupport.change(scheduler, input.worldName(), world -> {
            world.setTime(input.ticks());
            return ActionResult.success(null, MessageKey.of("worlds.result.time-set"),
                    world.getName(), WorldActionSupport.clock(world.getTime()), Long.toString(world.getTime()));
        });
    }
}
