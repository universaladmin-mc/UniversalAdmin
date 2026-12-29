package dev.universaladmin.modules.moderation;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Filter/limit for {@link PunishmentRepository#findByQuery} - backs the
 * punishment list and every count, always newest-first. {@code null} is "any".
 *
 * @param targetId who was punished
 * @param actorId  who punished
 * @param types    of which kinds
 * @param active   {@code true} means "currently in force" (see {@link Punishment#isActiveAt}), {@code false} "no longer in force"
 * @param text     is somewhere in the player's name or the reason; {@code #12} is the punishment with that number
 * @param limit    how many at most
 * @param offset   how many of the newest to leave out, for the later pages of a list
 * @param addresses whether {@code text} also finds IP bans by the address they are stored under without a player
 *                 ({@link Punishment#withoutPlayer()}) - otherwise whoever may not see addresses could guess them here
 * @param nicks    the players whoever asks knows by a nick only: {@code text} finds them by that one, not by the recorded name
 */
public record PunishmentQuery(UUID targetId, UUID actorId, Set<PunishmentType> types, Boolean active, String text, int limit, int offset,
        boolean addresses, Map<UUID, String> nicks) {

    public PunishmentQuery {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, was " + limit);
        }
        if (offset < 0) {
            throw new IllegalArgumentException("offset must not be negative, was " + offset);
        }
        types = types == null ? null : Set.copyOf(types);
        nicks = Map.copyOf(nicks);
    }

    public PunishmentQuery(UUID targetId, UUID actorId, Set<PunishmentType> types, Boolean active, String text, int limit, int offset) {
        this(targetId, actorId, types, active, text, limit, offset, false, Map.of());
    }

    public PunishmentQuery(UUID targetId, Set<PunishmentType> types, Boolean active, int limit) {
        this(targetId, null, types, active, null, limit, 0);
    }

    /** The same for somebody who may see addresses, or may not. */
    public PunishmentQuery findingAddresses(boolean may) {
        return new PunishmentQuery(targetId, actorId, types, active, text, limit, offset, may, nicks);
    }

    /** The same for somebody who knows some players by a nick only, see {@link dev.universaladmin.core.PlayerNames#nicksTo}. */
    public PunishmentQuery knowing(Map<UUID, String> nicksOnly) {
        return new PunishmentQuery(targetId, actorId, types, active, text, limit, offset, addresses, nicksOnly);
    }

    public static PunishmentQuery forTarget(UUID targetId, int limit) {
        return new PunishmentQuery(targetId, null, null, limit);
    }
}
