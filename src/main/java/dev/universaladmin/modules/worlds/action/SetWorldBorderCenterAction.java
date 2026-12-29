package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.worlds.WorldFormat;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;

public final class SetWorldBorderCenterAction implements Action<SetWorldBorderCenterInput, Void> {

    public static final ActionId ID = WorldActionIds.SET_BORDER_CENTER;

    private final TaskScheduler scheduler;

    public SetWorldBorderCenterAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, SetWorldBorderCenterInput input) {
        return WorldActionSupport.change(scheduler, input.worldName(), world -> {
            world.getWorldBorder().setCenter(input.x(), input.z());
            return ActionResult.success(null, MessageKey.of("worlds.result.border-center"),
                    world.getName(), WorldFormat.number(input.x()), WorldFormat.number(input.z()));
        });
    }
}
