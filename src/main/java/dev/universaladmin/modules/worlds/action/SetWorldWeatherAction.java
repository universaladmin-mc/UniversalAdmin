package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import java.util.Locale;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;

public final class SetWorldWeatherAction implements Action<SetWorldWeatherInput, Void> {

    public static final ActionId ID = WorldActionIds.SET_WEATHER;

    private final TaskScheduler scheduler;

    public SetWorldWeatherAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, SetWorldWeatherInput input) {
        return WorldActionSupport.change(scheduler, input.worldName(), world -> {
            input.state().applyTo(world);
            return ActionResult.success(null, MessageKey.of("worlds.result.weather-set"),
                    world.getName(), MessageKey.of("worlds.gui.weather." + input.state().name().toLowerCase(Locale.ROOT)));
        });
    }
}
