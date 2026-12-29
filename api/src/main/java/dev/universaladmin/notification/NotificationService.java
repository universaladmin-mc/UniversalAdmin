package dev.universaladmin.notification;

import dev.universaladmin.permission.PermissionNode;
import java.time.Duration;
import java.util.UUID;
import net.kyori.adventure.text.Component;

/**
 * Delivers a {@link Notification} to a player or to every online staff
 * member with a given permission, plus server-wide broadcast/title/actionbar
 * delivery to every online player. In-game chat/title/actionbar are the only
 * channels today; Discord/web-push channels are future extension territory -
 * see docs/architecture/extensions.md - and will implement this same
 * interface rather than replace it.
 *
 * <p>The broadcast methods take an already-rendered {@link Component} rather
 * than a {@link Notification} - callers (e.g. the Server module's broadcast
 * actions) resolve/parse admin-authored MiniMessage text themselves via
 * {@link dev.universaladmin.localization.ComponentMessages}, since a
 * broadcast has no per-recipient title/severity the way a single-player
 * {@link Notification} does.
 */
public interface NotificationService {

    void notifyPlayer(UUID playerId, Notification notification);

    /**
     * Tells everybody online with {@code requiredPermission}, and nobody can
     * switch it off: for what must not be missed. For anything else there is
     * {@link #notifyStaff(AlertKind, Notification)}.
     */
    void notifyStaff(PermissionNode requiredPermission, Notification notification);

    /**
     * Tells everybody online who has the permission of {@code kind} and has
     * not switched it off for themselves - see {@link StaffAlerts}.
     *
     * @since 2.5
     */
    default void notifyStaff(AlertKind kind, Notification notification) {
        notifyStaff(kind.permission(), notification);
    }

    /** Sends {@code message} as a chat message to every currently online player. */
    void broadcast(Component message);

    /** Shows a title/subtitle to every currently online player for the given fade-in/stay/fade-out timings. */
    void broadcastTitle(Component title, Component subtitle, Duration fadeIn, Duration stay, Duration fadeOut);

    /** Shows {@code message} in the action bar of every currently online player. */
    void broadcastActionBar(Component message);
}
