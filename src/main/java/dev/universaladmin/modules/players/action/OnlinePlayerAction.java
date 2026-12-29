package dev.universaladmin.modules.players.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Reusable {@link Action} for "resolve the online target on the main
 * thread, mutate/read it, fail cleanly if they disconnected between GUI
 * render and click" - the shape shared by most single-target Players
 * actions (heal, feed, extinguish, toggles, numeric sets, effects,
 * gamemode, IP lookup; see {@code PlayerActionRegistrar}). Teleport and
 * inventory-contents actions don't fit this shape (they need a second
 * player, or a before/after diff for the audit entry) and get their own
 * {@link Action} classes instead.
 *
 * @param <I> input type; must expose the target's {@link UUID} via the
 *            {@code targetId} function passed to the constructor
 * @param <R> the action's result type
 */
public final class OnlinePlayerAction<I, R> implements Action<I, R> {

    private final ActionId id;
    private final TaskScheduler scheduler;
    private final Function<I, UUID> targetId;
    private final BiFunction<Player, I, R> work;
    private final MessageKey successKey;
    private final Description<I, R> description;
    private final BiFunction<Player, I, Optional<ValidationError>> check;

    public OnlinePlayerAction(
            ActionId id, TaskScheduler scheduler, Function<I, UUID> targetId, BiFunction<Player, I, R> work) {
        this(id, scheduler, targetId, work, null, null, (player, input) -> Optional.empty());
    }

    private OnlinePlayerAction(
            ActionId id, TaskScheduler scheduler, Function<I, UUID> targetId, BiFunction<Player, I, R> work,
            MessageKey successKey, Description<I, R> description, BiFunction<Player, I, Optional<ValidationError>> check) {
        this.id = id;
        this.scheduler = scheduler;
        this.targetId = targetId;
        this.work = work;
        this.successKey = successKey;
        this.description = description;
        this.check = check;
    }

    /**
     * The same action, telling the user what it did: {@code successKey}
     * with the arguments {@code description} builds from the player (after
     * the change), the input and the result.
     */
    public OnlinePlayerAction<I, R> describedAs(MessageKey successKey, Description<I, R> description) {
        return new OnlinePlayerAction<>(id, scheduler, targetId, work, successKey, description, check);
    }

    /**
     * The same action, refusing when {@code check} finds something - for
     * what an {@code ActionValidator} cannot know because it depends on the
     * player's live state, like their maximum health. Runs on the main
     * thread right before the change.
     */
    public OnlinePlayerAction<I, R> checking(BiFunction<Player, I, Optional<ValidationError>> check) {
        return new OnlinePlayerAction<>(id, scheduler, targetId, work, successKey, description, check);
    }

    /** Builds the success message's arguments - see {@link #describedAs}. */
    @FunctionalInterface
    public interface Description<I, R> {
        Object[] arguments(Player player, I input, R result);
    }

    @Override
    public ActionId id() {
        return id;
    }

    @Override
    public CompletableFuture<ActionResult<R>> execute(ActionContext context, I input) {
        CompletableFuture<ActionResult<R>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            Player player = Bukkit.getPlayer(targetId.apply(input));
            if (player == null) {
                // The GUI already rendered this target as online when the
                // button was clicked - this is the race-condition path
                // (player disconnected in between), not a normal NOT_FOUND.
                future.complete(ActionResult.failure(
                        ActionResult.FailureReason.NOT_FOUND, MessageKey.of("players.action.offline")));
                return;
            }
            try {
                Optional<ValidationError> refused = check.apply(player, input);
                if (refused.isPresent()) {
                    future.complete(ActionResult.failure(
                            refused.get().reason(), refused.get().messageKey(), refused.get().messageArgs().toArray()));
                    return;
                }
                R value = work.apply(player, input);
                future.complete(successKey == null
                        ? ActionResult.success(value)
                        : ActionResult.success(value, successKey, description.arguments(player, input, value)));
            } catch (IllegalArgumentException e) {
                // Bukkit setters throw this for an out-of-range value neither
                // the ActionValidator nor the check above caught.
                future.complete(ActionResult.failure(ActionResult.FailureReason.VALIDATION, e.getMessage()));
            } catch (RuntimeException e) {
                future.complete(ActionResult.failure(ActionResult.FailureReason.INTERNAL_ERROR, e.getMessage()));
            }
        });
        return future;
    }
}
