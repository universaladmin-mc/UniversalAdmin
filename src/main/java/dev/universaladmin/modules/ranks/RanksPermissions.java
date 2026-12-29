package dev.universaladmin.modules.ranks;

import dev.universaladmin.permission.PermissionDefault;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class RanksPermissions {

    /** See who has which rank. */
    public static final PermissionNode VIEW = PermissionNode.core("ranks.view");
    /** Remove somebody from the list who lost their rank and has not been back since. */
    public static final PermissionNode FORGET = PermissionNode.core("ranks.forget");

    private RanksPermissions() {
    }

    /** Nobody has a rank by being an operator - nor for any other reason than being given it. */
    static List<PermissionDefinition> all() {
        List<PermissionDefinition> all = new ArrayList<>(List.of(
                new PermissionDefinition(VIEW, "See who has which staff rank", PermissionDefault.OP),
                new PermissionDefinition(FORGET, "Remove former staff from the list of ranks", PermissionDefault.OP)));
        for (StaffRank rank : StaffRank.values()) {
            all.add(new PermissionDefinition(rank.node(),
                    "Staff rank " + rank.name().toLowerCase(Locale.ROOT) + ", with everything that belongs to it", PermissionDefault.FALSE));
        }
        all.add(new PermissionDefinition(Standing.WILDCARD_PROBE,
                "Not a rank, do not give it to anybody: tells UniversalAdmin who has every permission", PermissionDefault.FALSE));
        return all;
    }
}
