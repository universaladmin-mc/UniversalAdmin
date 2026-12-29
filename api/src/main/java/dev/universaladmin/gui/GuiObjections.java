package dev.universaladmin.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageService;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Says before a click what the {@linkplain dev.universaladmin.action.ActionGuard
 * guards} would say after it, so that a menu can grey a button out and name
 * the reason - see {@link GuiButton#against}. Only for showing: the action
 * asks again.
 *
 * @since 2.1
 */
public interface GuiObjections {

    /** Why {@code viewer} may not do {@code action} to {@code player}, as the text they read; empty if they may. */
    Optional<Component> against(Player viewer, ActionId action, ActionTarget player);

    /** Why {@code viewer} may not undo with {@code action} what {@code issuer} did; empty if they may. */
    Optional<Component> undoing(Player viewer, ActionId action, ActionTarget issuer);

    /** What the guards of {@code actions} say. */
    static GuiObjections of(ActionExecutor actions, MessageService messages) {
        return new GuiObjections() {
            @Override
            public Optional<Component> against(Player viewer, ActionId action, ActionTarget player) {
                return actions.objection(GuiActions.contextFor(viewer), action, player)
                        .map(objection -> ComponentMessages.render(GuiActions.failureText(messages, objection)));
            }

            @Override
            public Optional<Component> undoing(Player viewer, ActionId action, ActionTarget issuer) {
                return actions.undoObjection(GuiActions.contextFor(viewer), action, issuer)
                        .map(objection -> ComponentMessages.render(GuiActions.failureText(messages, objection)));
            }
        };
    }

    /** Never objects - for tests and tools. */
    static GuiObjections none() {
        return new GuiObjections() {
            @Override
            public Optional<Component> against(Player viewer, ActionId action, ActionTarget player) {
                return Optional.empty();
            }

            @Override
            public Optional<Component> undoing(Player viewer, ActionId action, ActionTarget issuer) {
                return Optional.empty();
            }
        };
    }
}
