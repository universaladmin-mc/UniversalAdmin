package dev.universaladmin.notification;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import java.util.Objects;
import org.bukkit.Material;

/**
 * One kind of thing staff are told without having asked: new reports,
 * punishments, a slow server. Everybody with its permission hears of it
 * until they switch it off for themselves ({@code /admin alerts}).
 *
 * <p>Register it with {@link dev.universaladmin.module.ModuleContext#registerAlert}
 * and send with {@link NotificationService#notifyStaff(AlertKind, Notification)}.
 * What must not be missed has no kind: send that to a permission, and nobody
 * can switch it off.
 *
 * @param id          namespaced and stored with everybody's choice, so it never changes: {@code tickets:new}
 * @param permission  who hears of it, and who sees the switch
 * @param name        a few words, for the switch and the answer to it
 * @param description when somebody is told
 * @param icon        what the switch looks like; it glints while the alert is on
 * @since 2.5
 */
public record AlertKind(Key id, PermissionNode permission, MessageKey name, MessageKey description, Material icon) {

    public AlertKind {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(permission, "permission");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(icon, "icon");
    }
}
