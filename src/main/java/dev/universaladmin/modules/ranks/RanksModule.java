package dev.universaladmin.modules.ranks;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.module.GuiIcon;
import dev.universaladmin.module.MenuGroup;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.modules.ranks.action.RankActions;
import dev.universaladmin.modules.ranks.command.RanksCommand;
import dev.universaladmin.modules.ranks.gui.RanksPage;
import dev.universaladmin.modules.ranks.jdbc.JdbcStaffRepository;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.permission.TopStaff;
import dev.universaladmin.status.Nicks;
import dev.universaladmin.status.StaffRanks;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.bukkit.Server;

/**
 * Staff ranks: four permissions, each with the rights that usually go with
 * it, and the rule that nobody acts against somebody of the same or a higher
 * rank ({@link RankGuard}). Ranks are given in the permission plugin, never
 * here. See docs/architecture/decisions/0036-staff-ranks.md.
 *
 * <p>There is no switch for it under {@code modules}: without ranks there is
 * nothing to switch off but the protection of operators, and that has its own
 * setting in the file - out of reach of whoever may change settings in the
 * game. So has what a later version adds to the ranks.
 */
public final class RanksModule implements Module {

    public static final ModuleId ID = ModuleId.core("ranks");

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.builder(ID, "Ranks")
            .description("Four staff ranks, each one permission; nobody acts against the same or a higher rank.")
            .icon(new GuiIcon("golden_helmet", "Ranks"))
            .menu(RanksPage.ID, RanksPermissions.VIEW)
            .menuOrder(80)
            .menuGroup(MenuGroup.SYSTEM)
            .color(GuiGlass.BROWN)
            .build();

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    /** The table before anything reads it - migrations run between every module's onLoad and onEnable. */
    @Override
    public void onLoad(ModuleContext context) {
        context.registerMigration(new RanksMigration());
    }

    @Override
    public void onEnable(ModuleContext context) {
        var platform = context.platform();
        Server bukkit = platform.plugin().getServer();
        RanksSettings.all().forEach(context::registerSetting);
        RanksPermissions.all().forEach(context::registerPermission);
        RankNodes nodes = new RankNodes(bukkit.getPluginManager(), RanksSettings.rightsVersion(platform.settings()));
        nodes.register(bukkit.getOnlinePlayers());
        context.resources().closeable(nodes);

        ServerStaff server = new BukkitStaff();
        StaffDirectory staff = new StaffDirectory(new JdbcStaffRepository(platform.storage().dataSource(), platform.scheduler(), context.logger()),
                server, platform.network(), Clock.systemUTC(), context.logger());
        // The guard first: until the ranks have been read it says no to what it cannot judge.
        context.registerGuard(new RankGuard(staff, platform.settings(), platform.network(), () -> platform.services().get(Nicks.class)));
        context.registerService(TopStaff.class, staff::top);
        context.registerService(StaffRanks.class, new StaffRanksView(staff));
        staff.load();
        NetworkListener remoteChange = staff::onNetworkChange;
        platform.network().subscribe(StaffDirectory.NETWORK_TOPIC, remoteChange);
        context.resources().closeable(() -> platform.network().unsubscribe(StaffDirectory.NETWORK_TOPIC, remoteChange));
        StaffTracker tracker = new StaffTracker(staff, server, platform.network());
        context.registerListener(tracker);
        context.resources().task(bukkit.getScheduler().runTaskTimer(platform.plugin(), tracker, 20L, StaffTracker.PERIOD_TICKS));

        context.registerAction(ActionDefinition.builder(new RankActions.Forget(staff))
                .permission(RanksPermissions.FORGET)
                .module(ID.key().name())
                .target(player -> Optional.of(ActionTarget.player(player.id(), player.name())))
                .auditArgs(player -> List.of(player.name()))
                .auditSummary(player -> "Removed " + player.name() + " from the staff ranks")
                .build());
        // An extension registers its permissions, and they are gone with it.
        Predicate<PermissionNode> exists = permission -> bukkit.getPluginManager().getPermission(permission.value()) != null;
        context.registerPage(new RanksPage(platform.guiFramework(), platform.messages(), platform.scheduler(), staff, platform.network(),
                platform.actionExecutor(), platform.settings(), exists));
        context.registerCommand(new RanksCommand(staff, platform.network(), platform.settings(), exists));
    }
}
