package dev.universaladmin.modules.ranks;

import java.time.Instant;
import java.util.UUID;

/**
 * What {@code playerId} was when {@code server} last saw them.
 *
 * @param server      the {@link dev.universaladmin.network.ScopeKeys key} of the server
 * @param knownSince  when that server first saw them with this standing
 * @param confirmedAt when it last did
 */
public record StaffRecord(UUID playerId, String server, String name, Standing standing, Instant knownSince, Instant confirmedAt) {
}
