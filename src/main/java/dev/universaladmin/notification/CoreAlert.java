package dev.universaladmin.notification;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import org.bukkit.Material;

/** UniversalAdmin's own alerts: their texts are {@code alerts.kind.<name>.*}, and {@code /admin alerts <name>} is their switch. */
public final class CoreAlert {

    private CoreAlert() {
    }

    public static AlertKind of(String name, PermissionNode permission, Material icon) {
        return new AlertKind(Key.core(name), permission,
                MessageKey.of("alerts.kind." + name + ".name"), MessageKey.of("alerts.kind." + name + ".description"), icon);
    }
}
