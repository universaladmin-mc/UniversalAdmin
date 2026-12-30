package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.UUID;

/**
 * A restore that waits for its player - at most one per player.
 *
 * @param server the server of the network it has to happen on ({@code null}: any). Each server has inventories
 *               of its own, so what was lost on one must not appear on another.
 * @param playerName    the real one
 * @param requestedById {@code null} for the console
 * @param askedAs       what whoever asked for it called the player: the nick, if that is what they had to go by
 */
public record RestoreOrder(
        UUID playerId, String playerName, long backupId, RestoreScope scope, String server,
        String requestedBy, UUID requestedById, Instant requestedAt, String askedAs) {

    public RestoreOrder {
        askedAs = askedAs == null ? playerName : askedAs;
    }

    /** For somebody who knows the player by another name than the recorded one. */
    public RestoreOrder calling(String name) {
        return new RestoreOrder(playerId, name, backupId, scope, server, requestedBy, requestedById, requestedAt, askedAs);
    }

    /** What the player's own data remembers of the last order they received. */
    String receipt() {
        return backupId + "@" + requestedAt.toEpochMilli();
    }
}
