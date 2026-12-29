package dev.universaladmin.modules.backups.command;

import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandMessages;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupTimes;
import dev.universaladmin.modules.backups.BackupsPermissions;
import dev.universaladmin.modules.backups.HiddenPlayers;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.RestoreService;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.modules.backups.action.RestoreBackupAction;
import dev.universaladmin.modules.backups.gui.BackupsGui;
import dev.universaladmin.network.NetworkService;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import org.bukkit.entity.Player;

/** {@code /admin backup}, {@code /admin backups} and {@code /admin restore}. */
public final class BackupCommands {

    private static final int LIST_LIMIT = 15;

    private BackupCommands() {
    }

    public static List<AdminCommand> all(BackupService backups, RestoreService restores, BackupsGui gui, NetworkService network) {
        Backups list = new Backups(backups, restores, gui);
        return List.of(new Backup(), list, new Restore(backups, list, network));
    }

    /** {@code /admin backup <player>} - takes one now. */
    static final class Backup extends BaseAdminCommand {

        Backup() {
            super("backup", BackupsPermissions.CREATE, MessageKey.of("commands.backup.usage"), MessageKey.of("commands.backup.description"));
        }

        @Override
        public void execute(CommandInvocation invocation) {
            if (invocation.argCount() < 1) {
                invocation.usage(this);
                return;
            }
            invocation.withPlayer(0, player -> invocation.run(BackupActionIds.CREATE, player));
        }

        @Override
        public List<String> complete(CommandInvocation invocation) {
            return players(invocation);
        }
    }

    /**
     * {@code /admin backups [player]} - the menu, or a list for the console.
     * The shortcut is spelled out: {@code /backup} and {@code /backups}
     * belong to plugins that back up the server.
     */
    static final class Backups extends BaseAdminCommand {

        private final BackupService backups;
        private final RestoreService restores;
        private final BackupsGui gui;

        Backups(BackupService backups, RestoreService restores, BackupsGui gui) {
            super("backups", BackupsPermissions.VIEW, MessageKey.of("commands.backups.usage"), MessageKey.of("commands.backups.description"));
            shortcuts("invbackups");
            this.backups = backups;
            this.restores = restores;
            this.gui = gui;
        }

        @Override
        public void execute(CommandInvocation invocation) {
            if (invocation.argCount() == 0) {
                if (invocation.player().isPresent()) {
                    gui.openEverybody(invocation.player().get());
                } else {
                    invocation.usage(this);
                }
                return;
            }
            invocation.withPlayer(0, player -> show(invocation, player));
        }

        /** Opens the backups of {@code target}, or lists them for a sender without a screen. */
        void show(CommandInvocation invocation, PlayerRef target) {
            Optional<Player> viewer = invocation.player();
            if (viewer.isPresent()) {
                gui.openPlayer(viewer.get(), target);
                return;
            }
            backups.of(target.id(), null, LIST_LIMIT).thenCombine(restores.waitingFor(target.id()), (found, waiting) -> {
                if (found.isEmpty()) {
                    invocation.reply("commands.backups.none", target.name());
                } else {
                    invocation.line("commands.backups.header", target.name(), String.valueOf(found.size()));
                    found.forEach(backup -> line(invocation, backup));
                }
                waiting.ifPresent(order -> invocation.line("commands.backups.waiting", String.valueOf(order.backupId()), order.requestedBy()));
                return null;
            }).exceptionally(error -> {
                invocation.reply("command.error.internal");
                return null;
            });
        }

        private static void line(CommandInvocation invocation, BackupSummary backup) {
            BackupSummary.Place place = backup.place();
            String where = place.world() == null ? "-" : !place.hasPosition() ? place.world()
                    : place.world() + " " + (int) Math.floor(place.x()) + " " + (int) Math.floor(place.y()) + " " + (int) Math.floor(place.z());
            invocation.line("commands.backups.entry", String.valueOf(backup.id()),
                    MessageService.markup(invocation.messages().get(MessageKey.of("backups.cause." + backup.cause().key()))),
                    BackupTimes.age(backup.createdAt()), place.server() == null ? where : place.server() + ": " + where,
                    String.valueOf(backup.counts().items()), String.valueOf(backup.counts().slots()));
        }

        @Override
        public List<String> complete(CommandInvocation invocation) {
            return players(invocation);
        }
    }

    /** {@code /admin restore <player> [id|last|death] [all|inventory|enderchest|xp]}. */
    static final class Restore extends BaseAdminCommand {

        private static final String LAST = "last";
        private static final String DEATH = "death";
        private static final String CONFIRM = "confirm";

        private final BackupService backups;
        private final Backups list;
        private final NetworkService network;

        Restore(BackupService backups, Backups list, NetworkService network) {
            super("restore", BackupsPermissions.RESTORE, MessageKey.of("commands.restore.usage"), MessageKey.of("commands.restore.description"));
            this.backups = backups;
            this.list = list;
            this.network = network;
        }

        @Override
        public void execute(CommandInvocation invocation) {
            if (invocation.argCount() < 1) {
                invocation.usage(this);
                return;
            }
            boolean confirmed = invocation.argCount() > 2 && invocation.currentArg().equalsIgnoreCase(CONFIRM);
            Optional<String> word = invocation.arg(2).filter(arg -> !arg.equalsIgnoreCase(CONFIRM));
            Optional<RestoreScope> scope = word.isEmpty() ? Optional.of(RestoreScope.EVERYTHING) : word.flatMap(RestoreScope::ofWord);
            if (scope.isEmpty()) {
                invocation.usage(this);
                return;
            }
            invocation.withPlayer(0, player -> {
                if (invocation.argCount() < 2) {
                    // Which one? Never guess what to replace somebody's inventory with.
                    if (invocation.sender().hasPermission(BackupsPermissions.VIEW.value())) {
                        list.show(invocation, player);
                    } else {
                        invocation.reply(CommandMessages.NO_PERMISSION);
                    }
                    return;
                }
                select(invocation, player, invocation.args().get(1)).ifPresent(selected -> selected.whenComplete((backup, error) ->
                        invocation.environment().scheduler().runOnMainThread(() -> {
                            if (error != null) {
                                invocation.reply("command.error.internal");
                            } else {
                                restore(invocation, player, backup.orElse(null), scope.get(), confirmed);
                            }
                        })));
            });
        }

        private Optional<CompletableFuture<Optional<BackupSummary>>> select(CommandInvocation invocation, PlayerRef player, String which) {
            // As in the menu: no backup that tells them a vanished player is online.
            Optional<HiddenPlayers> hidden = invocation.player().map(viewer -> HiddenPlayers.from(viewer, network, player));
            Predicate<BackupSummary> shown = backup -> hidden.isEmpty() || !hidden.get().hides(backup);
            if (which.equalsIgnoreCase(LAST)) {
                return Optional.of(backups.newest(player.id(), null, shown));
            }
            if (which.equalsIgnoreCase(DEATH)) {
                return Optional.of(backups.newest(player.id(), BackupCause.DEATH, shown));
            }
            try {
                return Optional.of(backups.find(Long.parseLong(which.replace("#", ""))).thenApply(found -> found.filter(shown)));
            } catch (NumberFormatException e) {
                invocation.reply("command.error.invalid-number", which);
                return Optional.empty();
            }
        }

        private void restore(CommandInvocation invocation, PlayerRef player, BackupSummary backup, RestoreScope scope, boolean confirmed) {
            if (backup == null || !backup.playerId().equals(player.id())) {
                invocation.reply("commands.restore.none", player.name(), invocation.args().get(1));
                return;
            }
            if (backup.restores() > 0 && !confirmed) {
                invocation.reply("commands.restore.again", String.valueOf(backup.id()), backup.restoredBy() == null ? "?" : backup.restoredBy(),
                        backup.restoredAt() == null ? "?" : BackupTimes.age(backup.restoredAt()));
                return;
            }
            if (backup.handedOut() > 0 && !confirmed) {
                invocation.reply("commands.restore.again-items", String.valueOf(backup.id()), String.valueOf(backup.handedOut()));
                return;
            }
            invocation.run(BackupActionIds.RESTORE, RestoreBackupAction.Input.of(backup.calling(player.name()), scope, false));
        }

        @Override
        public List<String> complete(CommandInvocation invocation) {
            return switch (invocation.argCount()) {
                case 0, 1 -> players(invocation);
                case 2 -> List.of(DEATH, LAST);
                case 3 -> Arrays.stream(RestoreScope.values()).map(RestoreScope::word).toList();
                case 4 -> List.of(CONFIRM);
                default -> List.of();
            };
        }
    }

    private static List<String> players(CommandInvocation invocation) {
        return invocation.argCount() <= 1 ? Arguments.visiblePlayerNames(invocation.sender()) : List.of();
    }
}
