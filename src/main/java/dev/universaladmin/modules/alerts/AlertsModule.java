package dev.universaladmin.modules.alerts;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.module.GuiIcon;
import dev.universaladmin.module.MenuGroup;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.modules.alerts.action.ChooseAlertAction;
import dev.universaladmin.modules.alerts.command.AlertsCommand;
import dev.universaladmin.modules.alerts.gui.AlertsPage;
import dev.universaladmin.modules.alerts.jdbc.JdbcAlertChoiceRepository;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.notification.AlertChoices;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Everybody on the staff chooses which alerts they get. Who is told what is
 * decided by {@link dev.universaladmin.notification.StaffAlerts}, this module
 * remembers the choices and has the switches. See
 * docs/architecture/decisions/0041-staff-alerts.md.
 *
 * <p>Without a switch of its own under {@code modules}: nobody has to touch
 * any of it, and without it everybody gets everything, as before.
 */
public final class AlertsModule implements Module {

    public static final ModuleId ID = ModuleId.core("alerts");

    /** How soon reading the choices is tried again after a start without the database. */
    private static final long RETRY_TICKS = 20L * 30;

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.builder(ID, "Alerts")
            .description("Everybody on the staff chooses which alerts they get.")
            .icon(new GuiIcon("note_block", "Alerts"))
            .menu(AlertsPage.ID, CorePermissions.MENU)
            .menuOrder(85)
            .menuGroup(MenuGroup.SYSTEM)
            .color(GuiGlass.YELLOW)
            .build();

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onLoad(ModuleContext context) {
        context.registerMigration(new AlertsMigration());
    }

    @Override
    public void onEnable(ModuleContext context) {
        var platform = context.platform();
        AlertChoiceStore choices = new AlertChoiceStore(
                new JdbcAlertChoiceRepository(platform.storage().dataSource(), platform.scheduler()), platform.network(), context.logger());
        choices.load();
        context.resources().task(platform.plugin().getServer().getScheduler().runTaskTimer(
                platform.plugin(), choices::load, RETRY_TICKS, RETRY_TICKS));
        context.registerService(AlertChoices.class, choices);
        NetworkListener remoteChange = choices::onNetworkChange;
        platform.network().subscribe(AlertChoiceStore.NETWORK_TOPIC, remoteChange);
        context.resources().closeable(() -> platform.network().unsubscribe(AlertChoiceStore.NETWORK_TOPIC, remoteChange));
        if (platform.network().enabled()) {
            context.registerListener(new JoinListener(choices));
        }

        context.registerAction(ActionDefinition.builder(new ChooseAlertAction(platform.alerts(), choices))
                .module(ID.key().name())
                .notAudited()
                .build());
        AlertsPage page = new AlertsPage(platform.guiFramework(), platform.messages(), platform.alerts(), platform.actionExecutor(), platform.scheduler());
        context.registerPage(page);
        context.registerCommand(new AlertsCommand(platform.alerts(), page));
    }

    /** Whoever comes from another server may have changed something there a moment ago. */
    private record JoinListener(AlertChoiceStore choices) implements Listener {

        @EventHandler(priority = EventPriority.MONITOR)
        public void onJoin(PlayerJoinEvent event) {
            choices.readAgain(event.getPlayer().getUniqueId());
        }
    }
}
