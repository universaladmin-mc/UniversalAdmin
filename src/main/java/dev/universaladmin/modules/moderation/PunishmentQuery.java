package dev.universaladmin.modules.moderation;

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
 */
public record PunishmentQuery(UUID targetId, UUID actorId, Set<PunishmentType> types, Boolean active, String text, int limit, int offset) {

    public PunishmentQuery {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, was " + limit);
        }
        if (offset < 0) {
            throw new IllegalArgumentException("offset must not be negative, was " + offset);
        }
        types = types == null ? null : Set.copyOf(types);
    }

    public PunishmentQuery(UUID targetId, Set<PunishmentType> types, Boolean active, int limit) {
        this(targetId, null, types, active, null, limit, 0);
    }

    public static PunishmentQuery forTarget(UUID targetId, int limit) {
        return new PunishmentQuery(targetId, null, null, limit);
    }
}
