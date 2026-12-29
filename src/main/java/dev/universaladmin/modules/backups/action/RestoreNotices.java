package dev.universaladmin.modules.backups.action;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupTimes;
import dev.universaladmin.modules.backups.RestoreOutcome;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Who hears about a restore: the player who got their things back, and whoever asked for one that had to wait. Main thread. */
public final class RestoreNotices {

    private final MessageService messages;

    public RestoreNotices(MessageService messages) {
        this.messages = messages;
    }

    void tellPlayer(UUID playerId, RestoreOutcome.Applied applied) {
        tell(playerId, "backups.notify.player." + applied.scope().key(), BackupTimes.age(applied.backup().createdAt()));
    }

    /** @param staffId {@code null} for the console */
    void tellStaff(UUID staffId, String playerName, RestoreOutcome.Applied applied) {
        tell(staffId, "backups.notify.staff-applied", String.valueOf(applied.backup().id()), playerName);
    }

    private void tell(UUID playerId, String key, Object... args) {
        Player player = playerId == null ? null : Bukkit.getPlayer(playerId);
        if (player != null) {
            player.sendMessage(LocaleScope.call(messages.localeOf(player), () -> ComponentMessages.render(
                    messages.get(MessageKey.of("command.prefix")) + messages.get(MessageKey.of(key), args))));
        }
    }
}
