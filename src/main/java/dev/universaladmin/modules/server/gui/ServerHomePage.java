package dev.universaladmin.modules.server.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.core.ComponentStatus;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.doctor.DoctorPage;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.ModuleNames;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.modules.server.MaintenanceScope;
import dev.universaladmin.modules.server.MaintenanceState;
import dev.universaladmin.modules.server.ServerDashboardSnapshot;
import dev.universaladmin.modules.server.ServerLifecycleService;
import dev.universaladmin.modules.server.ServerPermissions;
import dev.universaladmin.modules.server.action.BroadcastTitleInput;
import dev.universaladmin.modules.server.action.ServerActionIds;
import dev.universaladmin.player.Whereabouts;
import dev.universaladmin.update.UpdatesPage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code server.home} - the Server module's dashboard: live environment info
 * plus navigation into broadcast/maintenance/shutdown/restart.
 */
public final class ServerHomePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("server.home");

    private final ServerGuiContext ctx;

    public ServerHomePage(ServerGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ServerPermissions.VIEW, ServerPermissions.BROADCAST, ServerPermissions.MAINTENANCE,
                ServerPermissions.RESTART, ServerPermissions.SHUTDOWN, CorePermissions.DOCTOR, CorePermissions.UPDATE_APPLY);
    }

    @Override
    protected Component title(Player viewer) {
        return text("server.gui.home.title");
    }

    /** Uptime, players, memory and CPU change while you look. */
    @Override
    public boolean live() {
        return true;
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        boolean mayView = viewer.hasPermission(ServerPermissions.VIEW.value());
        if (mayView) {
            GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("server.gui.home.row.status"), statusTiles(viewer));
        }
        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIME, text("server.gui.home.row.broadcast"), List.of(
                new GuiButton(GuiItem.of(Material.PAPER, text("server.gui.home.broadcast-message"), wrapped("server.gui.home.broadcast-message-lore")),
                        ServerPermissions.BROADCAST, clickCtx -> promptBroadcastMessage(clickCtx.viewer())),
                new GuiButton(GuiItem.of(Material.OAK_SIGN, text("server.gui.home.broadcast-title"), wrapped("server.gui.home.broadcast-title-lore")),
                        ServerPermissions.BROADCAST, clickCtx -> promptBroadcastTitle(clickCtx.viewer())),
                new GuiButton(GuiItem.of(Material.NAME_TAG, text("server.gui.home.broadcast-actionbar"),
                        wrapped("server.gui.home.broadcast-actionbar-lore")),
                        ServerPermissions.BROADCAST, clickCtx -> promptBroadcastActionbar(clickCtx.viewer()))));
        if (mayView || viewer.hasPermission(ServerPermissions.MAINTENANCE.value())) {
            GuiRows.place(view, viewer, 2, 0, GuiGlass.ORANGE, text("server.gui.home.row.maintenance"), List.of(maintenanceTile(viewer)));
        }
        GuiRows.place(view, viewer, 3, 0, GuiGlass.RED, text("server.gui.home.row.lifecycle"), lifecycleButtons(viewer));
        view.place(GuiLayout.TOOL_RIGHT_2, new GuiButton(
                GuiItem.of(Material.NETHER_STAR, text("server.gui.home.updates"), wrapped("server.gui.home.updates-lore")),
                CorePermissions.UPDATE_APPLY, clickCtx -> ctx.guiPages().get(UpdatesPage.ID).ifPresent(clickCtx::open)), viewer);
        view.place(GuiLayout.TOOL_RIGHT_3, new GuiButton(
                GuiItem.of(Material.SPYGLASS, text("server.gui.home.doctor"), wrapped("server.gui.home.doctor-lore")),
                CorePermissions.DOCTOR, clickCtx -> ctx.guiPages().get(DoctorPage.ID).ifPresent(clickCtx::open)), viewer);
    }

    /** What the server is and how it is doing - the value in the name, readable without hovering. */
    private List<GuiButton> statusTiles(Player viewer) {
        ServerDashboardSnapshot snapshot = ctx.dashboardService().snapshot();
        String cpu = snapshot.cpuLoadPercent().isPresent()
                ? String.format(Locale.ROOT, "%.0f%%", snapshot.cpuLoadPercent().getAsDouble())
                : plain("server.gui.home.cpu-unavailable");
        return List.of(
                tile(Material.BOOK, "server.gui.home.version", "v" + snapshot.pluginVersion(),
                        wrapped("server.gui.home.version-lore", snapshot.pluginVersion(), snapshot.paperVersion(),
                                snapshot.minecraftVersion(), snapshot.javaVersion())),
                tile(Material.RECOVERY_COMPASS, "server.gui.home.uptime", DurationParser.format(snapshot.uptime()), List.of()),
                tile(Material.PLAYER_HEAD, "server.gui.home.players", Whereabouts.seen(viewer, Bukkit.getOnlinePlayers()) + " / " + snapshot.maxPlayers(), List.of()),
                tile(Material.GRASS_BLOCK, "server.gui.home.worlds", String.valueOf(snapshot.worldCount()), List.of()),
                tile(Material.REDSTONE, "server.gui.home.memory",
                        formatMegabytes(snapshot.usedMemoryBytes()) + " / " + formatMegabytes(snapshot.maxMemoryBytes()) + " MB", List.of()),
                tile(Material.COMPARATOR, "server.gui.home.cpu", cpu,
                        List.of(text("server.gui.home.cores", snapshot.availableProcessors()))),
                tile(Material.ENDER_CHEST, "server.gui.home.database", plain(databaseKey(snapshot.databaseStatus())), List.of()),
                tile(Material.BOOKSHELF, "server.gui.home.modules", String.valueOf(snapshot.enabledModules().size()),
                        List.of(Component.text(snapshot.enabledModules().stream().map(this::moduleName).sorted(String.CASE_INSENSITIVE_ORDER)
                                .collect(Collectors.joining(", ")), NamedTextColor.GRAY))));
    }

    private static String databaseKey(ComponentStatus status) {
        return switch (status) {
            case ONLINE -> "server.gui.home.database-fine";
            case DEGRADED -> "server.gui.home.database-slow";
            case OFFLINE, NOT_IMPLEMENTED -> "server.gui.home.database-gone";
        };
    }

    private String moduleName(String module) {
        return PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(ModuleNames.name(messages, ctx.modules(), module)));
    }

    private GuiButton tile(Material material, String labelKey, String value, List<Component> lore) {
        Component name = Component.join(JoinConfiguration.noSeparators(), text(labelKey),
                Component.text(": ", NamedTextColor.DARK_GRAY), Component.text(value, NamedTextColor.WHITE));
        return GuiButton.display(GuiItem.of(material, name, lore));
    }

    /** On or off, why, and a click to manage it. */
    private GuiButton maintenanceTile(Player viewer) {
        MaintenanceState state = ctx.maintenanceService().current();
        MaintenanceState network = ctx.maintenanceService().current(MaintenanceScope.NETWORK);
        boolean active = state.enabled() || network.enabled();
        List<Component> lore = new ArrayList<>(wrapped(active ? "server.gui.maintenance.on-effect" : "server.gui.maintenance.off-effect"));
        if (network.enabled()) {
            lore.add(text("server.gui.home.maintenance-network"));
        }
        MaintenanceState shown = state.enabled() ? state : network;
        if (active && shown.reason() != null && !shown.reason().isBlank()) {
            lore.add(text("server.gui.home.maintenance-reason", shown.reason()));
        }
        Component label = text("server.gui.maintenance.switch");
        if (!viewer.hasPermission(ServerPermissions.MAINTENANCE.value())) {
            return GuiButton.display(GuiSwitch.item(messages, Material.IRON_DOOR, active, label, lore));
        }
        lore.add(text("gui.hint.open"));
        return GuiButton.of(GuiSwitch.item(messages, Material.IRON_DOOR, active, label, lore),
                clickCtx -> clickCtx.open(new ServerMaintenancePage(ctx)));
    }

    /**
     * Restart, stop, and the button that calls either off - in the same place
     * whether something is counting down or not (ADR 0037).
     */
    private List<GuiButton> lifecycleButtons(Player viewer) {
        ServerLifecycleService.PendingSnapshot pending = ctx.lifecycleService().pending();
        GuiButton restart = new GuiButton(GuiItem.of(Material.RESPAWN_ANCHOR, text("server.gui.home.restart"),
                List.of(text("server.gui.home.restart-lore"), text("gui.hint.choose"))),
                ServerPermissions.RESTART, clickCtx -> new StopForm(ctx, false).open(clickCtx.viewer(), () -> this.open(clickCtx.viewer())));
        GuiButton shutdown = new GuiButton(GuiItem.of(Material.MAGMA_BLOCK, text("server.gui.home.shutdown"),
                List.of(text("server.gui.home.shutdown-lore"), text("gui.hint.choose"))),
                ServerPermissions.SHUTDOWN, clickCtx -> new StopForm(ctx, true).open(clickCtx.viewer(), () -> this.open(clickCtx.viewer())));
        if (pending.action() == ServerLifecycleService.PendingAction.NONE) {
            boolean mayStop = viewer.hasPermission(ServerPermissions.RESTART.value()) || viewer.hasPermission(ServerPermissions.SHUTDOWN.value());
            return mayStop ? List.of(restart, shutdown, GuiButton.display(GuiItem.of(Material.BARRIER, text("server.gui.home.cancel")))
                    .unavailable(text("server.gui.home.cancel-nothing"))) : List.of();
        }
        Component busy = text("server.gui.home.cancel-first");
        return List.of(restart.unavailable(busy), shutdown.unavailable(busy), cancelButton(viewer, pending));
    }

    /** Everybody on this page sees what is coming; calling it off needs the permission for starting it. */
    private GuiButton cancelButton(Player viewer, ServerLifecycleService.PendingSnapshot pending) {
        boolean stops = pending.action() == ServerLifecycleService.PendingAction.SHUTDOWN;
        List<Component> lore = new ArrayList<>();
        if (pending.reason() != null && !pending.reason().isBlank()) {
            lore.add(text("server.gui.home.maintenance-reason", pending.reason()));
        }
        Component name = text(stops ? "server.gui.home.shutdown-soon" : "server.gui.home.restart-soon",
                DurationParser.format(Duration.ofSeconds(pending.remainingSeconds())));
        if (!viewer.hasPermission((stops ? ServerPermissions.SHUTDOWN : ServerPermissions.RESTART).value())) {
            return GuiButton.display(GuiItem.of(Material.CLOCK, name, lore));
        }
        lore.add(text("server.gui.home.cancel-hint"));
        ActionId cancel = stops ? ServerActionIds.CANCEL_SHUTDOWN : ServerActionIds.CANCEL_RESTART;
        return GuiButton.of(GuiItem.of(Material.BARRIER, name, lore).glint(true),
                clickCtx -> ServerGuiActions.<Void>runAction(ctx, clickCtx.viewer(), cancel, null, () -> this.open(clickCtx.viewer())));
    }

    private String plain(String key) {
        return PlainTextComponentSerializer.plainText().serialize(text(key));
    }

    /** A multi-line message - the dialog keeps line breaks, so a broadcast can span several chat lines. */
    private void promptBroadcastMessage(Player viewer) {
        GuiForm.builder(text("server.gui.home.broadcast-message"))
                .multilineText("message", text("server.gui.prompt.message"), "", 255, 4)
                .open(viewer, text("server.gui.prompt.send"), text("gui.cancel"),
                        response -> submitOrReopen(viewer, response.text("message"),
                                message -> ServerGuiActions.runAction(ctx, viewer, ServerActionIds.BROADCAST_MESSAGE,
                                        message, () -> this.open(viewer))),
                        () -> this.open(viewer));
    }

    /** Title and subtitle in one form (ADR 0023). */
    private void promptBroadcastTitle(Player viewer) {
        GuiForm.builder(text("server.gui.home.broadcast-title"))
                .text("title", text("server.gui.prompt.title"), "", 128)
                .text("subtitle", text("server.gui.prompt.subtitle"), "", 128)
                .open(viewer, text("server.gui.prompt.send"), text("gui.cancel"),
                        response -> submitOrReopen(viewer, response.text("title"),
                                title -> ServerGuiActions.runAction(ctx, viewer, ServerActionIds.BROADCAST_TITLE,
                                        new BroadcastTitleInput(title, response.textOrNull("subtitle")), () -> this.open(viewer))),
                        () -> this.open(viewer));
    }

    private void promptBroadcastActionbar(Player viewer) {
        GuiTextInput.request(viewer, text("server.gui.home.broadcast-actionbar"), text("server.gui.prompt.message"), "",
                text("server.gui.prompt.send"), text("gui.cancel"),
                submitted -> submitOrReopen(viewer, submitted,
                        message -> ServerGuiActions.runAction(ctx, viewer, ServerActionIds.BROADCAST_ACTIONBAR,
                                message, () -> this.open(viewer))),
                () -> this.open(viewer));
    }

    private void submitOrReopen(Player viewer, String submitted, java.util.function.Consumer<String> onNonBlank) {
        if (submitted == null || submitted.isBlank()) {
            this.open(viewer);
            return;
        }
        onNonBlank.accept(submitted.trim());
    }

    private String formatMegabytes(long bytes) {
        return String.valueOf(bytes / (1024 * 1024));
    }
}
