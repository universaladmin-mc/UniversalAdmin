package dev.universaladmin.modules.moderation;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.PermissionNode;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Ends vanish, godmode and staff mode for a player who no longer has the
 * permission for it - after a rank change or {@code /deop} they would
 * otherwise stay invisible or invulnerable and could not even switch it off
 * themselves, as that needs the permission, too. Runs every two seconds on
 * the main thread; on join {@link VanishReconnectListener} and
 * {@link GodmodeSyncListener} check the same.
 */
final class StaffPermissionGuard implements Runnable {

    private final StaffModeService staffMode;
    private final VanishService vanish;
    private final GodmodeState godmode;
    private final MessageService messages;

    StaffPermissionGuard(StaffModeService staffMode, VanishService vanish, GodmodeState godmode, MessageService messages) {
        this.staffMode = staffMode;
        this.vanish = vanish;
        this.godmode = godmode;
        this.messages = messages;
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (staffMode.isActive(id)) {
                // Vanish and godmode belong to staff mode while it is on.
                if (lost(player, ModerationPermissions.STAFFMODE)) {
                    staffMode.exit(player).thenAccept(outcome -> {
                        if (outcome == StaffModeService.ExitOutcome.RESTORED) {
                            tell(player, "moderation.toggle.staff-mode");
                        }
                    });
                }
                continue;
            }
            if (vanish.isVanished(id) && lost(player, ModerationPermissions.VANISH)) {
                vanish.apply(player, false);
                tell(player, "moderation.toggle.vanish");
            }
            if (godmode.isEnabled(id) && lost(player, ModerationPermissions.GODMODE)) {
                godmode.setEnabled(id, false);
                player.setInvulnerable(false);
                GodmodeMarker.mark(player, false);
                tell(player, "moderation.toggle.godmode");
            }
        }
    }

    private static boolean lost(Player player, PermissionNode permission) {
        return !player.hasPermission(permission.value());
    }

    private void tell(Player player, String what) {
        LocaleScope.run(messages.localeOf(player), () -> player.sendMessage(ComponentMessages.render(messages.get(
                MessageKey.of("moderation.enforcement.permission-lost"), MessageService.markup(messages.get(MessageKey.of(what)))))));
    }
}
