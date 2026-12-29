package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.GameRule;
import org.bukkit.World;

/**
 * The one fully-generic gamerule action - covers every current and future
 * Minecraft gamerule with no per-rule code, via {@link
 * World#setGameRuleValue(String, String)}. That untyped, string-based
 * setter (alongside its {@code getGameRuleValue(String)}/{@code
 * GameRule.getByName} counterparts used by the GUI layer) is flagged
 * deprecated-for-removal on the target Paper API build, but its typed
 * replacement chain ({@code Registry#GAME_RULE.match}/{@code
 * GameRule#getName()}) is *also* flagged deprecated-for-removal on the same
 * build with no published documentation yet for whatever eventually
 * replaces both - see docs/user/modules/worlds.md's "Gamerules" section.
 * Rather than guess at undocumented pre-release replacement semantics and
 * risk a silent correctness bug, this deliberately keeps using the
 * still-functional, well-documented string API, suppressed rather than
 * chased.
 */
@SuppressWarnings({"deprecation", "removal"})
public final class SetGameRuleAction implements Action<SetGameRuleInput, WorldChange> {

    public static final ActionId ID = WorldActionIds.SET_GAME_RULE;

    private final TaskScheduler scheduler;

    public SetGameRuleAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<WorldChange>> execute(ActionContext context, SetGameRuleInput input) {
        return WorldActionSupport.change(scheduler, input.worldName(), world -> {
            Optional<GameRuleChange> change = GameRuleChange.of(input.ruleName(), input.value());
            if (change.isEmpty() || world.getGameRuleValue(change.get().rule()) == null) {
                return ActionResult.failure(ActionResult.FailureReason.VALIDATION, MessageKey.of("worlds.action.unknown-gamerule"),
                        input.ruleName());
            }
            String rule = change.get().rule();
            String value = change.get().value();
            String before = world.getGameRuleValue(rule);
            if (value == null || !accepted(world, rule, value)) {
                return ActionResult.failure(ActionResult.FailureReason.VALIDATION, MessageKey.of("worlds.action.invalid-gamerule-value"),
                        input.value(), rule);
            }
            String after = world.getGameRuleValue(rule);
            return ActionResult.success(new WorldChange(world.getName(), rule, before, after),
                    MessageKey.of("worlds.result.gamerule-set"), world.getName(), name(rule), readable(after), readable(before));
        });
    }

    /** What the game calls the rule, in the reader's language. */
    private static Object name(String rule) {
        GameRule<?> known = GameRule.getByName(rule);
        return known == null ? rule : MessageService.markup("<lang_or:'" + known.translationKey() + "':'" + rule + "'>");
    }

    /** "on" and "off" in the reader's language instead of true and false; a number stays one. */
    private static Object readable(String value) {
        return switch (String.valueOf(value)) {
            case "true" -> MessageKey.of("gui.on");
            case "false" -> MessageKey.of("gui.off");
            default -> String.valueOf(value);
        };
    }

    /** A server that checks the range of a rule itself refuses by throwing. */
    private static boolean accepted(World world, String rule, String value) {
        try {
            return world.setGameRuleValue(rule, value);
        } catch (IllegalArgumentException outOfRange) {
            return false;
        }
    }
}
