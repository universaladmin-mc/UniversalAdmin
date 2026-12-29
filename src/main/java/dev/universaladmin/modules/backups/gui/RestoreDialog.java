package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupsSettings;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.modules.backups.action.RestoreBackupAction;
import dev.universaladmin.player.Whereabouts;
import dev.universaladmin.settings.CoreSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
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
        // Giving something out a second time is always asked for, whatever the setting says.
        if (!ctx.settings().get(CoreSettings.GUI_CONFIRMATIONS) && !backup.summary().usedBefore()) {
            restore(viewer, scope, onThisServer);
            return;
        }
        BackupSummary summary = backup.summary();
        List<Component> warnings = ctx.texts().warnings(summary);
        List<Component> body = new ArrayList<>(lines(scope));
        body.add(when(viewer, onThisServer));
        otherWorld(viewer).ifPresent(body::add);
        if (ctx.settings().get(BackupsSettings.keep(BackupCause.RESTORE)) > 0) {
            body.add(ctx.texts().text("backups.gui.restore.undo"));
        } else {
            body.add(ctx.texts().text("backups.gui.restore.no-undo"));
        }
        body.addAll(warnings);
        ConfirmationDialog.Builder question = ConfirmationDialog
                .ask(ctx.texts().text("backups.gui.restore.title", summary.playerName(), String.valueOf(summary.id())))
                .danger(warnings.isEmpty() ? ConfirmationDialog.DangerLevel.WARNING : ConfirmationDialog.DangerLevel.DANGEROUS)
                .confirmLabel(ctx.texts().text("backups.gui.restore.confirm"));
        body.forEach(question::line);
        question.open(viewer, ctx.framework(), ctx.messages(), confirmed -> restore(confirmed.viewer(), scope, onThisServer));
    }

    /** By the name the page shows. */
    private PlayerRef player() {
        return new PlayerRef(backup.summary().playerId(), backup.summary().playerName());
    }

    /** At once, at the next join, or on the server it belongs to. */
    private Component when(Player viewer, boolean onThisServer) {
        BackupSummary summary = backup.summary();
        if (!onThisServer && !ctx.restores().here(summary.place().server())) {
            return ctx.texts().text("backups.gui.restore.when-server", summary.place().server());
        }
        return ctx.texts().text(Whereabouts.here(viewer, player()).isPresent()
                ? "backups.gui.restore.when-now" : "backups.gui.restore.when-join");
    }

    /** On a server with an inventory per world, the restored items land in the one of the world the player is in now. */
    private Optional<Component> otherWorld(Player viewer) {
        BackupSummary.Place place = backup.summary().place();
        if (place.world() == null || !ctx.restores().here(place.server())) {
            return Optional.empty();
        }
        return Whereabouts.here(viewer, player())
                .map(player -> player.getWorld().getName())
                .filter(now -> !withoutDimension(now).equals(withoutDimension(place.world())))
                .map(now -> ctx.texts().text("backups.gui.restore.other-world", place.world(), now));
    }

    /** A world, its nether and its end belong together - also for the plugins that separate inventories. */
    static String withoutDimension(String world) {
        for (String dimension : List.of("_nether", "_the_end")) {
            if (world.endsWith(dimension)) {
                return world.substring(0, world.length() - dimension.length());
            }
        }
        return world;
    }

    private void restore(Player viewer, RestoreScope scope, boolean onThisServer) {
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), ctx.messages(), viewer, BackupActionIds.RESTORE,
                RestoreBackupAction.Input.of(backup.summary(), scope, onThisServer), null, () -> page.open(viewer));
    }
}
