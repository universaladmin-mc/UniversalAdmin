package dev.universaladmin.update;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import java.util.concurrent.CompletableFuture;

/**
 * Backs {@code /admin update} and the updates page: which plugins have a newer
 * release. Installs nothing - {@link ApplyUpdateAction} does, once whoever
 * looked has confirmed it.
 */
public final class CheckUpdatesAction implements Action<Void, UpdateList> {

    public static final ActionId ID = ActionId.core("update.check");

    private final UpdateFinder finder;
    private final ShownUpdates shown;

    public CheckUpdatesAction(UpdateFinder finder, ShownUpdates shown) {
        this.finder = finder;
        this.shown = shown;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<UpdateList>> execute(ActionContext context, Void input) {
        return finder.look().thenApply(list -> {
            shown.remember(context.actor(), list);
            return ActionResult.success(list);
        });
    }
}
