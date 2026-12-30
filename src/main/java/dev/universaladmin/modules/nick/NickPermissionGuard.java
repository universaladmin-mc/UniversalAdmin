package dev.universaladmin.modules.nick;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Ends the nick of a player who loses the permission for it - after a rank
 * change or {@code /deop} they would otherwise go on under it and could not
 * end it themselves, as that needs the permission, too. Whoever brought their
 * nick along without having the permission here has lost nothing, see
 * {@link NickRuntimeState#broughtAlong}. Runs every two seconds on the main
 * thread; on join {@link NickListener} checks.
 */
final class NickPermissionGuard implements Runnable {

    private final NickService nicks;
    private final NickRuntimeState state;
    private final MessageService messages;

    NickPermissionGuard(NickService nicks, NickRuntimeState state, MessageService messages) {
        this.nicks = nicks;
        this.state = state;
        this.messages = messages;
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            state.active(id).ifPresent(active -> {
                if (player.hasPermission(NickPermissions.USE.value())) {
                    state.forgetBroughtAlong(id);
                } else if (!state.isBroughtAlong(id)) {
                    nicks.takeOff(player);
                    nicks.delete(id);
                    player.sendMessage(ComponentMessages.render(
                            messages.get(player, MessageKey.of("nick.lost-permission"), active.nick().name())));
                }
            });
        }
    }
}
