package dev.universaladmin.modules.ranks;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What this server itself can say about somebody right now, from any thread. */
interface ServerStaff {

    /** What {@code playerId} is, if they are online here. */
    Optional<Standing> online(UUID playerId);

    /** {@link Standing#OPERATOR} or {@link Standing#ALL_PERMISSIONS} if they are that, whatever rank they have besides. */
    Optional<Standing> power(UUID playerId);

    /** Whether they are an operator here - the server knows that of offline players, too. */
    boolean operator(UUID playerId);

    /** Every operator of this server, online or not, with their name. */
    Map<UUID, String> operators();
}
