package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.worlds.WorldFormat;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;
import org.bukkit.WorldBorder;

public final class SetWorldBorderDamageAction implements Action<SetWorldBorderDamageInput, Void> {

    public static final ActionId ID = WorldActionIds.SET_BORDER_DAMAGE;

    private final TaskScheduler scheduler;

    public SetWorldBorderDamageAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, SetWorldBorderDamageInput input) {
        return WorldActionSupport.change(scheduler, input.worldName(), world -> {
            WorldBorder border = world.getWorldBorder();
            border.setDamageAmount(input.amount());
            border.setDamageBuffer(input.buffer());
            return ActionResult.success(null, MessageKey.of("worlds.result.border-damage"),
                    world.getName(), WorldFormat.number(input.amount()), WorldFormat.number(input.buffer()));
        });
    }
}
