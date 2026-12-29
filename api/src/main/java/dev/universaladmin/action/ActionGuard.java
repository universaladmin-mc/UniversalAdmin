package dev.universaladmin.action;

import java.util.Optional;

/**
 * Has a say, on top of the permissions, in who may act against whom - the
 * place for staff ranks ("a moderator cannot ban an admin") or for players
 * nobody may touch. UniversalAdmin's own staff ranks are such a guard.
 *
 * <p>{@link ActionExecutor} asks every guard before every action that is
 * done to a player ({@link ActionDefinition#affected()}), whichever module
 * or extension it belongs to and wherever it comes from: menu, command,
 * template, Discord. A guard can only object, never allow what the
 * permissions forbid; the first objection counts. Register one from a
 * module's {@code onEnable} with {@code ModuleContext#registerGuard}. It
 * counts from the next action on, until the module is disabled.
 *
 * <p>Not asked are the console and the plugin's own housekeeping
 * ({@link ActorType#CONSOLE}, {@link ActorType#SYSTEM}), so nobody can lock
 * themselves out, and whoever acts on themselves. A rule that punishes by
 * itself ({@link ActorType#AUTOMATIC}, since 2.3) is asked about: it has no
 * rank, so whoever has one is best protected from it.
 *
 * @since 2.1
 */
@FunctionalInterface
public interface ActionGuard {

    /**
     * Called for every such action, on whatever thread it is started from,
     * often the main thread: answer from memory. If this throws, the action
     * does not happen.
     *
     * @param context who wants to act, and from where. Not always a player: somebody on Discord
     *                ({@link ActorType#REMOTE}) and a rule of the plugin ({@link ActorType#AUTOMATIC}) have no
     *                {@link Actor#playerId()} - do not mistake them for the console
     * @param action  what they want to do
     * @param player  to whom; may be offline or never have joined, and {@link ActionTarget#playerId()} is
     *                {@code null} if only the name is known
     * @return why not, as the text they get to read - usually
     *         {@code ValidationError.of(FailureReason.NOT_PERMITTED, key, args)} -, or empty for no objection
     */
    Optional<ValidationError> check(ActionContext context, ActionId action, ActionTarget player);

    /**
     * Called when somebody is about to undo what somebody else did to a
     * player - lift their ban, remove their warning. {@link #check} was asked
     * about the player before. The same rules apply; no objection by default.
     *
     * @param context who wants to undo it
     * @param action  the action that undoes it
     * @param issuer  whose doing it was
     * @since 2.3
     */
    default Optional<ValidationError> checkUndo(ActionContext context, ActionId action, ActionTarget issuer) {
        return Optional.empty();
    }
}
