package dev.universaladmin.moderation;

import dev.universaladmin.action.Actor;
import java.util.UUID;

/**
 * Decides who may punish whom, in addition to the permissions - the place
 * for a staff hierarchy ("a moderator cannot ban an admin"). UniversalAdmin
 * has none of its own and allows everything.
 *
 * <p>An extension provides one from its module's {@code onEnable}:
 *
 * <pre>{@code context.registerService(ModerationPolicy.class, new RankPolicy(...));}</pre>
 *
 * It counts from the next punishment on, whichever way that comes - menu,
 * command, template, Discord - and until the extension is disabled. There is
 * one policy per server; registering a second fails.
 *
 * @since 2.0
 */
@FunctionalInterface
public interface ModerationPolicy {

    /**
     * Whether {@code actor} may do {@code type} to {@code targetId}. If not,
     * they are told so and nothing happens. If this throws, the punishment
     * does not happen either.
     *
     * <p>Called for every punishment, often on the main thread: answer from
     * memory. Lifting a punishment is not asked about.
     *
     * @param actor    who punishes; not always a player - the console, Discord and the plugin itself have no
     *                 {@link Actor#playerId()}
     * @param type     what they are about to do
     * @param targetId the player it is about, who may be offline or never have joined
     */
    boolean canPunish(Actor actor, PunishmentType type, UUID targetId);
}
