package dev.universaladmin.permission;

import dev.universaladmin.core.ServiceRegistry;
import java.util.UUID;
import org.bukkit.Bukkit;

/**
 * Who has nobody above them on this server: an owner, and an operator (or
 * whoever has every permission) without a lower rank. A rule that hands a
 * decision to somebody else makes an exception for them, or on a small server
 * nobody could decide it.
 *
 * <p>Offered by the Ranks module through the
 * {@link dev.universaladmin.core.ServiceRegistry}; answers from memory, on any
 * thread.
 */
@FunctionalInterface
public interface TopStaff {

    boolean includes(UUID player);

    /** Asks the Ranks module each time - and while it is off, whether they are an operator. */
    static TopStaff of(ServiceRegistry services) {
        return player -> services.get(TopStaff.class).map(top -> top.includes(player))
                .orElseGet(() -> Bukkit.getOfflinePlayer(player).isOp());
    }
}
