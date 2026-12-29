package dev.universaladmin.modules.moderation;

import dev.universaladmin.action.Actor;
import java.util.UUID;

/**
 * Who sees a vanished player - the seam for future vanish tiers ("hidden
 * from everyone except senior staff"). There are none today, so the default
 * is the one thing that is actually requested:
 * {@code universaladmin.bypass.vanish}. Not open to extensions: it is looked
 * up once while the module starts, before any extension does - unlike
 * {@link dev.universaladmin.moderation.ModerationPolicy}.
 */
public interface VanishVisibilityPolicy {

    /** Whether {@code viewer} may see a player vanished at {@code level}. */
    boolean canSee(Actor viewer, UUID vanishedPlayerId, VanishLevel level);

    static VanishVisibilityPolicy bypassPermissionOnly() {
        return (viewer, vanishedPlayerId, level) -> viewer.hasPermission(ModerationPermissions.BYPASS_VANISH);
    }
}
