package dev.universaladmin.modules.ranks;

import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.Locale;

/**
 * The four staff ranks, lowest first. A rank is one permission that brings
 * its rights along ({@link RankRights}), so a permission plugin assigns it
 * with one line.
 *
 * <p>Under a root of its own, not {@code universaladmin.}: our docs recommend
 * {@code universaladmin.*} for admins, which would make every one of them an
 * owner. For the same reason no rank is a child of another.
 */
public enum StaffRank {
    HELPER(Standing.HELPER, RankRights.HELPER),
    MODERATOR(Standing.MODERATOR, RankRights.MODERATOR),
    ADMIN(Standing.ADMIN, RankRights.ADMIN),
    OWNER(Standing.OWNER, RankRights.OWNER);

    private final Standing standing;
    private final List<PermissionNode> rights;

    StaffRank(Standing standing, List<PermissionNode> rights) {
        this.standing = standing;
        this.rights = rights;
    }

    /** {@code uarank.helper} and so on. */
    public PermissionNode node() {
        return PermissionNode.of("uarank." + name().toLowerCase(Locale.ROOT));
    }

    public Standing standing() {
        return standing;
    }

    /** The permissions that come with it, the ones of the lower ranks included. */
    public List<PermissionNode> rights() {
        return rights;
    }

    /** The same on a server that has them as they were in {@code version}. */
    List<PermissionNode> rights(RightsVersion version) {
        return rights.stream().filter(right -> RankRights.SINCE.getOrDefault(right, RankRights.FIRST).compareTo(version) <= 0).toList();
    }
}
