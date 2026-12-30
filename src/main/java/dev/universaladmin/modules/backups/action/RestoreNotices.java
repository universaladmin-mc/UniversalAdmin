package dev.universaladmin.modules.backups.action;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupTimes;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreOutcome;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.player.Whereabouts;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Who hears about a restore: the player who got their things back, and whoever asked for one that had to wait. Main thread. */
public final class RestoreNotices {

    /** Whoever asked for a restore hears how it ended in any case; this is for the others. */
    public static final AlertKind ALERT = CoreAlert.of("failed-restores", BackupsPermissions.RESTORE, Material.CHEST);

    private final MessageService messages;
    private final StaffAlerts alerts;

    public RestoreNotices(MessageService messages, StaffAlerts alerts) {
        this.messages = messages;
        this.alerts = alerts;
    }

    void tellPlayer(UUID playerId, RestoreOutcome.Applied applied) {
        tell(playerId, "backups.notify.player." + applied.scope().key(), BackupTimes.age(applied.backup().createdAt()));
    }

    /** Tells whoever asked for a restore that had to wait - unless they are not to know that the player is here. */
    void tellStaff(RestoreOrder order, RestoreOutcome.Applied applied) {
        Player staff = order.requestedById() == null ? null : Bukkit.getPlayer(order.requestedById());
        if (staff == null) {
            return;
        }
        called(staff, order).ifPresent(player -> {
            String id = String.valueOf(order.backupId());
            if (applied.unreadable() > 0) {
                tell(staff, "backups.notify.staff-applied-partly", id, player, String.valueOf(applied.unreadable()));
            } else {
                tell(staff, "backups.notify.staff-applied", id, player);
            }
        });
    }

    /** A waiting restore did not work out: everybody who could do something about it hears it once, not only who asked for it. */
    void tellGivenUp(RestoreOutcome.GivenUp givenUp) {
        RestoreOrder order = givenUp.order();
        String key = "backups.notify.given-up-" + givenUp.obstacle().name().toLowerCase(Locale.ROOT);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.getUniqueId().equals(order.requestedById()) || alerts.wants(staff, ALERT)) {
                called(staff, order).ifPresent(player -> tell(staff, key, String.valueOf(order.backupId()), player));
            }
        }
    }

    /**
     * What to call the player to {@code staff}; empty for whoever is not to
     * know that they are here. Somebody who may not look behind nicks knows
     * them by the name they ordered the restore with, if at all - and nothing
     * of them once they have another one.
     */
    private static Optional<String> called(Player staff, RestoreOrder order) {
        boolean byNick = staff.getUniqueId().equals(order.requestedById()) && !PlayerNames.mayKnow(staff, order.playerId())
                && !order.askedAs().equalsIgnoreCase(order.playerName());
        String name = byNick ? order.askedAs() : order.playerName();
        return byNick && !PlayerNames.isNick(order.playerId(), name) ? Optional.empty()
                : Whereabouts.here(staff, new PlayerRef(order.playerId(), name)).map(here -> name);
    }

    private void tell(UUID playerId, String key, Object... args) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            tell(player, key, args);
        }
    }

    private void tell(Player player, String key, Object... args) {
        player.sendMessage(LocaleScope.call(messages.localeOf(player), () -> ComponentMessages.render(
                messages.get(MessageKey.of("command.prefix")) + messages.get(MessageKey.of(key), args))));
    }
}
