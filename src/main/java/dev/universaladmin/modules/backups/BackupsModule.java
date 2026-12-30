package dev.universaladmin.modules.backups;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.Source;
import dev.universaladmin.backup.InventoryBackups;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.module.GuiIcon;
import dev.universaladmin.module.MenuGroup;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.modules.backups.action.ApplyWaitingRestoreAction;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.modules.backups.action.CancelRestoreAction;
import dev.universaladmin.modules.backups.action.CreateBackupAction;
import dev.universaladmin.modules.backups.action.RestoreBackupAction;
import dev.universaladmin.modules.backups.action.RestoreNotices;
import dev.universaladmin.modules.backups.action.TakeBackupItemAction;
import dev.universaladmin.modules.backups.action.TeleportToBackupAction;
import dev.universaladmin.modules.backups.command.BackupCommands;
import dev.universaladmin.modules.backups.gui.BackupListPage;
import dev.universaladmin.modules.backups.gui.BackupsGui;
import dev.universaladmin.modules.backups.gui.BackupsGuiContext;
import dev.universaladmin.modules.backups.gui.BackupsPlayerMenuEntry;
import dev.universaladmin.modules.backups.jdbc.JdbcBackupRepository;
import dev.universaladmin.modules.backups.jdbc.JdbcRestoreOrderRepository;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;

/**
 * Inventory backups: what players carry is stored when they die, leave,
 * join or change worlds and before UniversalAdmin empties an inventory, and
 * staff give it back - completely, in part or item by item, also to a player
 * who is offline. Wiring only - see {@link BackupRules} for what is stored
 * and {@link RestoreService} for how it is given back (ADR 0030).
 */
public final class BackupsModule implements Module {

    public static final ModuleId ID = ModuleId.core("backups");

    private static final long SECOND_TICKS = 20L;
    private static final long CLEANUP_TICKS = 20L * 60 * 60;
    private static final long FIRST_CLEANUP_TICKS = 20L * 60;
    /** How long stopping the server waits for the last backups. */
    private static final long BYTES_PER_MEGABYTE = 1024 * 1024;
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.builder(ID, "Inventory backups")
            .description("Stores what players carry when they die, leave or change worlds, and gives it back.")
            .icon(new GuiIcon("recovery_compass", "Inventory backups"))
            .menu(BackupListPage.ID, BackupsPermissions.VIEW)
            .menuOrder(27)
            .menuGroup(MenuGroup.PLAYERS)
            .color(GuiGlass.BLUE)
            .build();

    private BackupService backups;
    private BackupTaker taker;

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onLoad(ModuleContext context) {
        context.registerMigration(new BackupsMigration());
        context.registerMigration(new RestoreAskedNameMigration());
    }

    @Override
    public void onEnable(ModuleContext context) {
        UniversalAdmin platform = context.platform();
        SettingsService settings = platform.settings();
        BackupsSettings.all().forEach(context::registerSetting);
        BackupsPermissions.all().forEach(context::registerPermission);

        BukkitPlayerInventories players = new BukkitPlayerInventories(platform.services(), platform.network());
        backups = new BackupService(new JdbcBackupRepository(platform.storage().dataSource(), platform.scheduler()),
                new InventoryPacker(new PaperItemCodec(), context.logger()), cause -> settings.get(BackupsSettings.keep(cause)),
                () -> settings.get(BackupsSettings.KEEP_MEGABYTES) * BYTES_PER_MEGABYTE, platform.scheduler(), context.logger());
        RestoreService restores = new RestoreService(backups,
                new JdbcRestoreOrderRepository(platform.storage().dataSource(), platform.scheduler()),
                players, platform.network(), () -> settings.get(BackupsSettings.JOIN_DELAY), platform.scheduler(), context.logger());
        taker = new BackupTaker(backups, players, () -> settings.get(BackupsSettings.INTERVAL), context.logger());

        registerActions(context, players, restores);

        BackupsGuiContext guiContext = new BackupsGuiContext(platform.guiFramework(), platform.messages(), platform.scheduler(),
                platform.actionExecutor(), settings, backups, restores, platform.network());
        context.registerPage(new BackupListPage(guiContext));
        context.registerPlayerMenuEntry(new BackupsPlayerMenuEntry(guiContext));
        BackupCommands.all(backups, restores, new BackupsGui(guiContext), platform.network()).forEach(context::registerCommand);

        context.registerListener(new BackupListener(taker, restores));
        context.registerService(InventoryBackups.class, taker);
        NetworkListener announced = message -> restores.onAnnounced(UUID.fromString(message.get("player", "")));
        platform.network().subscribe(RestoreService.NETWORK_TOPIC, announced);
        context.resources().closeable(() -> platform.network().unsubscribe(RestoreService.NETWORK_TOPIC, announced));

        Plugin plugin = platform.plugin();
        BukkitScheduler timer = plugin.getServer().getScheduler();
        context.resources().task(timer.runTaskTimer(plugin, () -> {
            taker.tick();
            applyWaiting(platform, restores);
        }, SECOND_TICKS, SECOND_TICKS));
        context.resources().task(timer.runTaskTimer(plugin, () -> cleanUp(context, settings), FIRST_CLEANUP_TICKS, CLEANUP_TICKS));
        // Already online: UniversalAdmin was reloaded.
        List<UUID> online = plugin.getServer().getOnlinePlayers().stream().map(Player::getUniqueId).toList();
        restores.resume().thenRun(() -> online.forEach(restores::onJoin));
    }

    /**
     * When the server stops, plugins are disabled while everybody is still
     * online - no quit event comes any more, so what they carry is stored
     * here, and the database stays open until that is done.
     */
    @Override
    public void onDisable(ModuleContext context) {
        if (taker == null) {
            return;
        }
        for (Player player : List.copyOf(context.platform().plugin().getServer().getOnlinePlayers())) {
            taker.take(player, BackupCause.QUIT, null);
        }
        backups.finish(STOP_TIMEOUT);
    }

    private void cleanUp(ModuleContext context, SettingsService settings) {
        backups.deleteOlderThan(settings.get(BackupsSettings.KEEP_DAYS)).whenComplete((deleted, error) -> {
            if (error != null) {
                context.logger().log(Level.WARNING, "Could not clean up old inventory backups", error);
            } else if (deleted > 0) {
                context.logger().info(() -> "Deleted " + deleted + " inventory backup(s) older than "
                        + settings.get(BackupsSettings.KEEP_DAYS) + " days.");
            }
        });
    }

    private static void applyWaiting(UniversalAdmin platform, RestoreService restores) {
        ActionContext server = new ActionContext(Actor.system("Inventory backups"), Source.SYSTEM);
        for (RestoreOrder order : restores.due()) {
            platform.actionExecutor().execute(BackupActionIds.APPLY_WAITING, server, order);
        }
    }

    private void registerActions(ModuleContext context, PlayerInventories players, RestoreService restores) {
        UniversalAdmin platform = context.platform();
        RestoreNotices notices = new RestoreNotices(platform.messages(), platform.alerts());
        context.registerAlert(RestoreNotices.ALERT);
        String module = ID.key().name();
        context.registerAction(ActionDefinition.builder(new CreateBackupAction(backups, players, platform.scheduler()))
                .permission(BackupsPermissions.CREATE)
                .module(module)
                .target(target -> Optional.of(player(target.id(), target.name())))
                .auditSummary(target -> "Backed up the inventory of " + PlayerNames.real(target.id(), target.name()))
                .auditDetails((target, result) -> result instanceof ActionResult.Success<BackupSummary> success
                        ? AuditDetails.builder().correlationId(correlation(success.value().id())).build()
                        : AuditDetails.EMPTY)
                .build());
        context.registerAction(ActionDefinition.builder(new RestoreBackupAction(restores, notices, platform.messages(), platform.scheduler()))
                .permission(BackupsPermissions.RESTORE)
                .module(module)
                .target(input -> Optional.of(player(input.playerId(), input.playerName())))
                .auditArgs(input -> List.of(String.valueOf(input.backupId()), "text:backups.scope." + input.scope().key()))
                .auditSummary(input -> "Restored inventory backup #" + input.backupId() + " (" + input.scope().word() + ") of "
                        + PlayerNames.real(input.playerId(), input.playerName()))
                .auditDetails((input, result) -> AuditDetails.builder().correlationId(correlation(input.backupId()))
                        .newValue(result instanceof ActionResult.Success<RestoreOutcome> success
                                && success.value() instanceof RestoreOutcome.Waiting ? "waiting" : null)
                        .build())
                .build());
        context.registerAction(ActionDefinition.builder(new ApplyWaitingRestoreAction(restores, notices, platform.scheduler()))
                .permission(BackupsPermissions.RESTORE)
                .module(module)
                .target(order -> Optional.of(player(order.playerId(), order.playerName())))
                .auditArgs(order -> List.of(String.valueOf(order.backupId()), "text:backups.scope." + order.scope().key(), order.requestedBy()))
                .auditSummary(order -> "Inventory backup #" + order.backupId() + " (" + order.scope().word() + ") reached "
                        + PlayerNames.real(order.playerId(), order.playerName()) + ", restored by " + order.requestedBy())
                .auditDetails((order, result) -> AuditDetails.builder().correlationId(correlation(order.backupId())).build())
                .build());
        context.registerAction(ActionDefinition.builder(new CancelRestoreAction(restores))
                .permission(BackupsPermissions.RESTORE)
                .module(module)
                .target(order -> Optional.of(player(order.playerId(), order.playerName())))
                .auditArgs(order -> List.of(String.valueOf(order.backupId())))
                .auditSummary(order -> "Called off restoring inventory backup #" + order.backupId() + " of "
                        + PlayerNames.real(order.playerId(), order.playerName()))
                .auditDetails((order, result) -> AuditDetails.builder().correlationId(correlation(order.backupId())).build())
                .build());
        context.registerAction(ActionDefinition.builder(new TakeBackupItemAction(backups, restores, players, platform.scheduler()))
                .permission(BackupsPermissions.TAKE)
                .module(module)
                .target(input -> Optional.of(player(input.playerId(), input.playerName())))
                .auditArgs(input -> List.of(String.valueOf(input.backupId()), String.valueOf(input.amount()), "lang:" + input.itemKey()))
                .auditSummary(input -> "Gave " + PlayerNames.real(input.playerId(), input.playerName()) + " " + input.amount() + "x " + input.itemKey().substring(input.itemKey().lastIndexOf('.') + 1)
                        + " from inventory backup #" + input.backupId())
                .auditDetails((input, result) -> AuditDetails.builder().correlationId(correlation(input.backupId())).build())
                .build());
        context.registerAction(ActionDefinition.builder(
                        new TeleportToBackupAction(backups, restores, platform.scheduler(), platform.network()))
                .permission(BackupsPermissions.TELEPORT)
                .module(module)
                .target(input -> Optional.of(player(input.playerId(), input.playerName())))
                .affectsNobody()
                .auditArgs(input -> List.of(String.valueOf(input.backupId())))
                .auditSummary(input -> "Teleported to where inventory backup #" + input.backupId() + " of "
                        + PlayerNames.real(input.playerId(), input.playerName()) + " was taken")
                .auditDetails((input, result) -> AuditDetails.builder().correlationId(correlation(input.backupId())).build())
                .build());
    }

    /** The input names them as whoever runs it knows them, the audit log by the real name. */
    private static ActionTarget player(UUID id, String name) {
        return ActionTarget.player(id, PlayerNames.real(id, name));
    }

    private static String correlation(long backupId) {
        return "backup#" + backupId;
    }
}
