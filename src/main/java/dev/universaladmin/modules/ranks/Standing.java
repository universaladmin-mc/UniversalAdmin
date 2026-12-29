package dev.universaladmin.modules.ranks;

import dev.universaladmin.permission.PermissionNode;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Where somebody stands among the staff: a {@link StaffRank}, or none but all
 * the power there is.
 *
 * <p>An operator without a rank stands above an admin and below an owner. On
 * a server without ranks that is all that counts. On one with ranks nobody
 * but an owner outranks somebody who could make themselves an operator again
 * anyway - and an owner does, or the operators would be above them.
 */
public enum Standing {
    NONE(0, false),
    HELPER(1, true),
    MODERATOR(2, true),
    ADMIN(3, true),
    /** An operator of this server without a rank. */
    OPERATOR(4, false),
    /** Has the permission {@code *} - which is every rank at once and therefore none. */
    ALL_PERMISSIONS(4, false),
    OWNER(5, true);

    /** Nobody gets this one on purpose: whoever has it has {@code *} or {@code uarank.*}. */
    static final PermissionNode WILDCARD_PROBE = PermissionNode.of("uarank.every-permission");

    private final int level;
    private final boolean ranked;

    Standing(int level, boolean ranked) {
        this.level = level;
        this.ranked = ranked;
    }

    public int level() {
        return level;
    }

    /** Whether it comes from a rank the owner of the server gave them. */
    public boolean ranked() {
        return ranked;
    }

    /** The key of its name in the language files. */
    public String labelKey() {
        return "ranks.standing." + name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * What somebody with these permissions is; a rank they were given counts
     * more than being an operator or having {@code *}.
     *
     * @param given every permission they were given by name, asked for only if
     *              {@code permissions} says yes to everything
     */
    static Standing of(Predicate<PermissionNode> permissions, boolean operator, Supplier<Set<String>> given) {
        if (!permissions.test(WILDCARD_PROBE)) {
            Standing rank = rankOf(permissions);
            return rank == NONE && operator ? OPERATOR : rank;
        }
        Set<String> names = given.get();
        // A permission plugin that writes out what "*" means lists every rank - and the probe.
        Standing rank = names.contains(WILDCARD_PROBE.value()) ? NONE : rankOf(node -> names.contains(node.value()));
        return rank != NONE ? rank : operator ? OPERATOR : ALL_PERMISSIONS;
    }

    /** The highest rank among {@code permissions}, {@link #NONE} without one. */
    static Standing rankOf(Predicate<PermissionNode> permissions) {
        Standing highest = NONE;
        for (StaffRank rank : StaffRank.values()) {
            if (permissions.test(rank.node())) {
                highest = rank.standing();
            }
        }
        return highest;
    }

    static Standing higher(Standing one, Standing other) {
        return other.level > one.level ? other : one;
    }
}
