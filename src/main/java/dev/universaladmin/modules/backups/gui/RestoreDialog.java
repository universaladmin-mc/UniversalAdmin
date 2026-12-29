package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupsSettings;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.modules.backups.action.RestoreBackupAction;
import dev.universaladmin.settings.CoreSettings;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Asks before a restore, and says what the staff member has to know: what
 * is replaced, when the player gets it, and everything that speaks against
 * it - the backup was restored before, the player had kept the items, ...
 */
final class RestoreDialog {

    private final BackupsGuiContext ctx;
    private final BackupService.Loaded backup;
    /** Shown again afterwards. */
    private final GuiPage page;

    RestoreDialog(BackupsGuiContext ctx, BackupService.Loaded backup, GuiPage page) {
        this.ctx = ctx;
        this.backup = backup;
        this.page = page;
    }

    /** The lines below a restore button. */
    List<Component> lines(RestoreScope scope) {
        List<Component> lines = new ArrayList<>();
        lines.add(ctx.texts().text("backups.gui.restore.replaces." + scope.key()));
        int unreadable = backup.contents().unreadable(scope);
        if (unreadable > 0) {
            lines.add(ctx.texts().text("backups.gui.restore.unreadable", String.valueOf(unreadable)));
        }
        return lines;
    }

    void confirm(Player viewer, RestoreScope scope, boolean onThisServer) {
        if (!ctx.settings().get(CoreSettings.GUI_CONFIRMATIONS)) {
            restore(viewer, scope, onThisServer);
            return;
        }
        BackupSummary summary = backup.summary();
        List<Component> warnings = ctx.texts().warnings(summary);
        List<Component> body = new ArrayList<>(lines(scope));
        body.add(when(onThisServer));
        if (ctx.settings().get(BackupsSettings.keep(BackupCause.RESTORE)) > 0) {
            body.add(ctx.texts().text("backups.gui.restore.undo"));
        } else {
            body.add(ctx.texts().text("backups.gui.restore.no-undo"));
        }
        body.addAll(warnings);
        ConfirmationDialog.open(viewer, ctx.framework(), ctx.messages(),
                ctx.texts().text("backups.gui.restore.title", summary.playerName(), String.valueOf(summary.id())), body,
                warnings.isEmpty() ? ConfirmationDialog.DangerLevel.WARNING : ConfirmationDialog.DangerLevel.DANGEROUS,
                confirmed -> restore(confirmed.viewer(), scope, onThisServer), GuiClickContext::back);
    }

    /** At once, at the next join, or on the server it belongs to. */
    private Component when(boolean onThisServer) {
        BackupSummary summary = backup.summary();
        if (!onThisServer && !ctx.restores().here(summary.place().server())) {
            return ctx.texts().text("backups.gui.restore.when-server", summary.place().server());
        }
        return ctx.texts().text(Bukkit.getPlayer(summary.playerId()) != null
                ? "backups.gui.restore.when-now" : "backups.gui.restore.when-join");
    }

    private void restore(Player viewer, RestoreScope scope, boolean onThisServer) {
        BackupSummary summary = backup.summary();
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), ctx.messages(), viewer, BackupActionIds.RESTORE,
                new RestoreBackupAction.Input(summary.playerId(), summary.playerName(), summary.id(), scope, onThisServer, summary.restores()),
                null, () -> page.open(viewer));
    }
}
