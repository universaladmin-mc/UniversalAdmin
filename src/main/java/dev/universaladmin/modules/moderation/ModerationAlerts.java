package dev.universaladmin.modules.moderation;

import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import java.util.List;
import org.bukkit.Material;

/** What staff hear of from the moderation without having asked, each with a switch in {@code /admin alerts}. */
public final class ModerationAlerts {

    public static final AlertKind PUNISHMENTS = CoreAlert.of("punishments", ModerationPermissions.NOTIFY, Material.IRON_AXE);
    public static final AlertKind FREEZE_QUITS = CoreAlert.of("freeze-quits", ModerationPermissions.FREEZE, Material.PACKED_ICE);
    public static final AlertKind NOTES = CoreAlert.of("notes", ModerationPermissions.NOTES, Material.WRITABLE_BOOK);
    public static final AlertKind ALTS = CoreAlert.of("alts", ModerationPermissions.ALTS, Material.ENDER_EYE);

    private ModerationAlerts() {
    }

    static List<AlertKind> all() {
        return List.of(PUNISHMENTS, FREEZE_QUITS, NOTES, ALTS);
    }
}
