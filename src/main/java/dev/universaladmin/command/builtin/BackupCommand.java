package dev.universaladmin.command.builtin;

import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.storage.backup.BackupResult;
import dev.universaladmin.storage.backup.CreateBackupAction;
import dev.universaladmin.storage.backup.DataBackup;
import java.util.Locale;

/** {@code /admin backup} - copies UniversalAdmin's own data, see {@link DataBackup}. */
public final class BackupCommand implements AdminCommand {

    @Override
    public String name() {
        return "backup";
    }

    @Override
    public PermissionNode permission() {
        return CorePermissions.BACKUP;
    }

    @Override
    public MessageKey usage() {
        return MessageKey.of("command.backup.usage");
    }

    @Override
    public MessageKey description() {
        return MessageKey.of("command.backup.description");
    }

    @Override
    public void execute(CommandInvocation invocation) {
        invocation.<Void, BackupResult>run(CreateBackupAction.ID, null, result -> {
            invocation.reply("command.backup.created",
                    DataBackup.FOLDER + "/" + result.folder().getFileName(), megabytes(result.bytes()));
            if (!result.withDatabase()) {
                invocation.reply("command.backup.no-database");
            }
        });
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / (1024.0 * 1024.0));
    }
}
