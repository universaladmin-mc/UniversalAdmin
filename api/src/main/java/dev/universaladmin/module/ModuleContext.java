package dev.universaladmin.module;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionEventListener;
import dev.universaladmin.action.ActionGuard;
import dev.universaladmin.audit.AuditListener;
import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.StatusToggle;
import dev.universaladmin.health.HealthCheck;
import dev.universaladmin.health.HealthCheckRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.storage.Migration;
import java.util.logging.Logger;
import org.bukkit.event.Listener;

/**
 * What a {@link Module} receives on {@link Module#onLoad}/{@link Module#onEnable}/{@link Module#onDisable}.
 *
 * <p>A context is a module-scoped view over the shared {@link UniversalAdmin}
 * platform: the same registries and services every module (built-in or
 * extension) uses, plus a logger already prefixed with the module id and a
 * {@link ModuleResources} for anything that needs cleanup on disable.
 *
 * <p>The {@code register*} methods are the recommended way to contribute to
 * the platform: each registers into the shared registry <i>and</i> arranges
 * for the entry to be removed again when the module is disabled, so a module
 * (especially an extension that can be disabled at runtime) never leaves a
 * dangling command, page, action or listener behind.
 *
 * <p>One context is built per module by {@code ModuleManager} and reused
 * across all three lifecycle calls.
 */
public record ModuleContext(ModuleId moduleId, UniversalAdmin platform, Logger logger, ModuleResources resources) {

    static ModuleContext of(ModuleId moduleId, UniversalAdmin platform) {
        Logger moduleLogger = Logger.getLogger(platform.logger().getName() + "." + moduleId);
        // A logger does not ask its parent's filter - and there is one that keeps a database outage to one message.
        moduleLogger.setFilter(platform.logger().getFilter());
        ModuleResources resources = new ModuleResources(platform.plugin(), moduleId);
        return new ModuleContext(moduleId, platform, moduleLogger, resources);
    }

    /** Registers a database migration. Call from {@link Module#onLoad} - see that method's javadoc. */
    public void registerMigration(Migration migration) {
        platform.storage().migrations().register(migration, moduleId.key());
    }

    public <I, R> void registerAction(ActionDefinition<I, R> definition) {
        platform.actions().register(definition);
        resources.closeable(() -> platform.actions().unregister(definition.id()));
    }

    public void registerPage(GuiPage page) {
        platform.guiPages().register(page);
        resources.closeable(() -> platform.guiPages().unregister(page.id()));
    }

    public void registerCommand(AdminCommand command) {
        platform.commands().register(command);
        resources.closeable(() -> platform.commands().unregister(command.name()));
    }

    public void registerPlayerMenuEntry(PlayerMenuEntry entry) {
        platform.playerMenu().register(entry);
        resources.closeable(() -> platform.playerMenu().unregister(entry.id()));
    }

    /** Adds a switch to the main menu's "My status" row. @since 1.7 */
    public void registerStatusToggle(StatusToggle toggle) {
        platform.statusToggles().register(toggle);
        resources.closeable(() -> platform.statusToggles().unregister(toggle.id()));
    }

    /** Adds something the server can do at a fixed time to the schedule, for as long as this module is on. @since 2.4 */
    public void registerTaskKind(TaskKind kind) {
        platform.taskKinds().register(kind);
        resources.closeable(() -> platform.taskKinds().unregister(kind.id()));
    }

    /**
     * Gives an alert a switch in {@code /admin alerts}, for everybody with its
     * permission - see {@link AlertKind}.
     *
     * @since 2.5
     */
    public void registerAlert(AlertKind kind) {
        platform.alerts().register(kind);
        resources.closeable(() -> platform.alerts().unregister(kind));
    }

    /**
     * Registers a permission node. Nodes registered after UniversalAdmin
     * itself finished enabling (an extension) are synced to Bukkit by the
     * extension loader right after the module enables.
     */
    public void registerPermission(PermissionDefinition definition) {
        platform.permissions().register(definition);
        resources.closeable(() -> platform.permissions().unregister(definition.node()));
    }

    public <T> void registerSetting(SettingDefinition<T> definition) {
        platform.settingRegistry().register(definition);
        resources.closeable(() -> platform.settingRegistry().unregister(definition.key()));
    }

    /** Publishes {@code instance} for other modules - see {@link dev.universaladmin.core.ServiceRegistry}. */
    public <T> void registerService(Class<T> type, T instance) {
        platform.services().register(type, instance);
        resources.closeable(() -> platform.services().unregister(type, instance));
    }

    public void registerListener(Listener listener) {
        resources.listener(listener);
    }

    /** Observes every audit event - see {@link dev.universaladmin.audit.AuditService#subscribe}. */
    public void subscribeAudit(AuditListener listener) {
        platform.auditService().subscribe(listener);
        resources.closeable(() -> platform.auditService().unsubscribe(listener));
    }

    /**
     * Gives {@code guard} a say in who may act against whom - see {@link ActionGuard}.
     *
     * @since 2.1
     */
    public void registerGuard(ActionGuard guard) {
        platform.actionExecutor().addGuard(guard);
        resources.closeable(() -> platform.actionExecutor().removeGuard(guard));
    }

    /**
     * Adds a line to {@code /admin doctor}: whether something this module
     * needs works, and what to do if it does not - see {@link HealthCheck}.
     *
     * @param id   unique within this module's namespace, e.g. {@code bot}
     * @param name what it looks at, in one or two words, e.g. "Discord bot"
     * @throws IllegalStateException    if this namespace already has a check with this id
     * @throws IllegalArgumentException for a module of UniversalAdmin itself, whose checks are built in
     * @since 2.5
     */
    public void registerHealthCheck(String id, MessageKey name, HealthCheck check) {
        HealthCheckRegistry.Entry entry = new HealthCheckRegistry.Entry(Key.of(moduleId.key().namespace(), id), name, check);
        platform.services().get(HealthCheckRegistry.class).ifPresent(checks -> {
            checks.register(entry);
            resources.closeable(() -> checks.unregister(entry.id()));
        });
    }

    /** Observes every action execution - see {@link dev.universaladmin.action.ActionEvent}. */
    public void subscribe(ActionEventListener listener) {
        platform.actionExecutor().subscribe(listener);
        resources.closeable(() -> platform.actionExecutor().unsubscribe(listener));
    }
}
