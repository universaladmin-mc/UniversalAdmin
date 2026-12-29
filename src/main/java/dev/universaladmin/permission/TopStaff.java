package dev.universaladmin.permission;

import java.util.UUID;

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
}
