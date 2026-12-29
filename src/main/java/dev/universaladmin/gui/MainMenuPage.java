package dev.universaladmin.gui;

import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.MenuGroup;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.status.MaintenanceStatus;
import dev.universaladmin.status.Nicks;
import dev.universaladmin.status.PlayerStatus;
import dev.universaladmin.status.ReportOverview;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin}'s home screen - a dashboard (ADR 0027):
 *
 * <ul>
 *   <li>Row 1: how things stand - players online, open reports, TPS,
 *       maintenance, the network - and the viewer themselves. A tile opens
 *       the page it is about.</li>
 *   <li>Rows 2-4: one row per {@link MenuGroup}, headed by a coloured pane
 *       with its name, holding a button per {@link ModuleState#ENABLED}
 *       module with a main-menu entry - built-in modules and extensions
 *       alike - and what belongs to no module: finding a player, help with
 *       the team's rights, and help. A button is hidden when the viewer lacks
 *       the module's {@link ModuleDescriptor#menuPermissions()}.</li>
 *   <li>Row 5: "My status" - every {@link StatusToggle} the viewer may use,
 *       a lime dye while on, a grey one while off.</li>
 * </ul>
 *
 * The status tiles read the status services ({@link ReportOverview},
 * {@link MaintenanceStatus}, ...) when they are there and leave a tile out
 * when its module is not running.
 */
public final class MainMenuPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("main-menu");

    private static final Logger LOGGER = Logger.getLogger(MainMenuPage.class.getName());
    private static final int GROUP_COLUMNS = GuiLayout.COLUMNS - 1;
    private static final int GROUP_ROWS = 3;
    /** The page and the permissions of built-in modules, by name: the menu does not depend on the modules. */
    private static final GuiPageId MAINTENANCE = GuiPageId.core("server.maintenance");
    private static final PermissionNode MAINTENANCE_PERMISSION = PermissionNode.core("server.maintenance");
    private static final PermissionNode PLAYERS_PERMISSION = PermissionNode.core("players.view");

    private final ModuleRegistry moduleRegistry;
    private final GuiRegistry guiPages;
    private final StatusToggleRegistry toggles;
    private final ServiceRegistry services;
    private final NetworkService network;
    private final FindPlayer findPlayer;
    private final TaskScheduler scheduler;
    /** One module's button or switch must not take the whole menu away. */
    private final Contributed contributed;

    public MainMenuPage(GuiFramework framework, MessageService messages, ModuleRegistry moduleRegistry, GuiRegistry guiPages,
            StatusToggleRegistry toggles, ServiceRegistry services, NetworkService network, FindPlayer findPlayer,
            TaskScheduler scheduler) {
        super(ID, framework, messages);
        this.moduleRegistry = moduleRegistry;
        this.guiPages = guiPages;
        this.toggles = toggles;
        this.services = services;
        this.network = network;
        this.findPlayer = findPlayer;
        this.scheduler = scheduler;
        this.contributed = new Contributed(messages, LOGGER);
    }

    /** Players online, TPS, open reports and your own switches change while you look. */
    @Override
    public boolean live() {
        return true;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, CorePermissions.MENU);
    }

    @Override
    protected Component title(Player viewer) {
        return text("gui.main-menu.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        renderStatus(view, viewer);
        int placed = renderGroups(view, viewer);
        renderToggles(view, viewer);
        if (placed == 0) {
            view.place(GuiLayout.CENTER_SLOT,
                    GuiItem.of(framework.icons().empty(), text("gui.empty")));
        }
    }

    // --- Row 1: status tiles -------------------------------------------------

    private void renderStatus(GuiView view, Player viewer) {
        // Vanished players count only for those who see them - the number must not give them away.
        List<? extends Player> seen = Bukkit.getOnlinePlayers().stream()
                .filter(player -> player.equals(viewer) || viewer.canSee(player)).toList();
        int vanished = services.get(PlayerStatus.class)
                .map(status -> (int) seen.stream().filter(player -> status.vanished(player.getUniqueId())).count()).orElse(0);
        tile(view, viewer, 10, module("players"),
                vanished > 0 ? List.of(text("gui.main-menu.status.players-vanished", vanished)) : List.of(),
                lore -> GuiItem.of(Material.PLAYER_HEAD, text("gui.main-menu.status.players", seen.size() - vanished), lore));
        services.get(ReportOverview.class).ifPresent(reports -> {
            int open = reports.openReports();
            tile(view, viewer, 11, module("reports"), List.of(), lore -> GuiItem.of(Material.BELL,
                    text(open == 0 ? "gui.main-menu.status.reports-none" : "gui.main-menu.status.reports", open), lore).glint(open > 0));
        });
        double tps = Math.min(20.0, Bukkit.getTPS()[0]);
        tile(view, viewer, 12, module("performance"), List.of(text("gui.main-menu.status.tps-hint")), lore -> GuiItem.of(Material.COMPARATOR,
                text(tps >= 18.0 ? "gui.main-menu.status.tps-good" : tps >= 15.0 ? "gui.main-menu.status.tps-slow" : "gui.main-menu.status.tps-bad",
                        String.format(Locale.ROOT, "%.1f", tps)), lore));
        services.get(MaintenanceStatus.class).ifPresent(maintenance -> {
            boolean on = maintenance.active();
            tile(view, viewer, 13, page(MAINTENANCE, has(MAINTENANCE_PERMISSION)),
                    wrapped(on ? "gui.main-menu.status.maintenance-on-hint" : "gui.main-menu.status.maintenance-off-hint"),
                    lore -> GuiItem.of(Material.IRON_DOOR,
                            text(on ? "gui.main-menu.status.maintenance-on" : "gui.main-menu.status.maintenance-off"), lore).glint(on));
        });
        if (network.enabled()) {
            tile(view, viewer, 14, module("network"), List.of(), lore -> GuiItem.of(Material.ENDER_EYE,
                    text("gui.main-menu.status.network", network.servers().size(), NetworkVisibility.players(viewer, network).size()), lore));
        }
        tile(view, viewer, 16, services.get(PlayerTools.class).map(tools -> new Target(has(PLAYERS_PERMISSION), ctx -> {
            framework.sessions().sessionFor(viewer.getUniqueId()).pushHistory(() -> this.open(viewer));
            tools.openProfile(viewer, new PlayerRef(viewer.getUniqueId(), viewer.getName()));
        })), me(viewer), lore -> GuiItem.playerHead(viewer, text("gui.main-menu.status.me", viewer.getName()), lore));
    }

    /** What a click on a tile opens, and who may. */
    private record Target(Predicate<Player> openTo, GuiButton.ClickHandler open) {
    }

    private static Predicate<Player> has(PermissionNode permission) {
        return viewer -> viewer.hasPermission(permission.value());
    }

    /** The main page of a built-in module, if it is running and has one. */
    private Optional<Target> module(String name) {
        return moduleRegistry.get(ModuleId.core(name))
                .filter(found -> moduleRegistry.state(found.descriptor().id()) == ModuleState.ENABLED)
                .map(Module::descriptor)
                .filter(descriptor -> descriptor.homePage() != null)
                .flatMap(descriptor -> page(descriptor.homePage(), descriptor::opensFor));
    }

    private Optional<Target> page(GuiPageId page, Predicate<Player> openTo) {
        return guiPages.get(page).map(found -> new Target(openTo, ctx -> ctx.open(found)));
    }

    /** A tile that opens what it is about - or only shows it, to somebody who may not go there. */
    private void tile(GuiView view, Player viewer, int slot, Optional<Target> target, List<Component> facts, Function<List<Component>, GuiItem> item) {
        if (target.isEmpty() || !target.get().openTo().test(viewer)) {
            view.place(slot, item.apply(facts));
            return;
        }
        List<Component> lore = new ArrayList<>(facts);
        lore.add(text("gui.hint.open"));
        view.place(slot, GuiButton.of(item.apply(lore), target.get().open()), viewer);
    }

    private List<Component> me(Player viewer) {
        List<Component> lines = new ArrayList<>();
        Optional<PlayerStatus> status = services.get(PlayerStatus.class);
        status.filter(players -> players.vanished(viewer.getUniqueId())).ifPresent(on -> lines.add(text("gui.main-menu.status.me-vanished")));
        status.filter(players -> players.staffMode(viewer.getUniqueId())).ifPresent(on -> lines.add(text("gui.main-menu.status.me-staff-mode")));
        status.filter(players -> players.godmode(viewer.getUniqueId())).ifPresent(on -> lines.add(text("gui.main-menu.status.me-godmode")));
        services.get(Nicks.class).flatMap(nicks -> nicks.nick(viewer.getUniqueId()))
                .ifPresent(nick -> lines.add(text("gui.main-menu.status.me-nick", nick.name())));
        if (lines.isEmpty()) {
            lines.add(text("gui.main-menu.status.me-plain"));
        }
        return lines;
    }

    // --- Rows 2-4: module groups ----------------------------------------------

    /** @param order the position in the group, as {@link ModuleDescriptor#menuOrder()} */
    private record Entry(MenuGroup group, int order, String name, GuiButton button) {
    }

    private int renderGroups(GuiView view, Player viewer) {
        List<Entry> entries = entries(viewer);
        MenuGroup[] groups = MenuGroup.values();
        int[] rows = MoreButtonsPage.rows(Stream.of(groups).mapToInt(group -> of(group, entries).size()).toArray(), GROUP_COLUMNS, GROUP_ROWS);
        int row = 2;
        for (MenuGroup group : groups) {
            Component label = text("gui.main-menu.group." + group.name().toLowerCase(Locale.ROOT));
            List<GuiButton> buttons = fit(viewer, label, who -> of(group, entries(who)), rows[group.ordinal()] * GROUP_COLUMNS);
            // A group with more buttons than a row continues in the next one, under the same label.
            for (int start = 0; start < buttons.size(); start += GROUP_COLUMNS, row++) {
                view.place(row * GuiLayout.COLUMNS, GuiItem.glass(groupGlass(group), label, List.of()));
                for (int i = start; i < Math.min(buttons.size(), start + GROUP_COLUMNS); i++) {
                    view.place(row * GuiLayout.COLUMNS + 1 + (i - start), buttons.get(i), viewer);
                }
            }
        }
        return entries.size();
    }

    private List<Entry> entries(Player viewer) {
        return Stream.concat(moduleEntries(viewer), ownEntries(viewer))
                .filter(entry -> entry.button().isVisibleTo(viewer))
                .sorted(Comparator.comparingInt(Entry::order).thenComparing(Entry::name))
                .toList();
    }

    private static List<GuiButton> of(MenuGroup group, List<Entry> entries) {
        return entries.stream().filter(entry -> entry.group() == group).map(Entry::button).toList();
    }

    /** With enough extensions no row is long enough: the last place leads to the rest. */
    private List<GuiButton> fit(Player viewer, Component label, Function<Player, List<GuiButton>> buttons, int room) {
        return MoreButtonsPage.fit(framework, messages, scheduler, viewer, new MoreButtonsPage.Row(label, this::mayOpen, buttons), room);
    }

    private Stream<Entry> moduleEntries(Player viewer) {
        return moduleRegistry.withState(ModuleState.ENABLED).stream()
                .map(Module::descriptor)
                .filter(descriptor -> descriptor.homePage() != null && guiPages.get(descriptor.homePage()).isPresent())
                .filter(descriptor -> descriptor.opensFor(viewer))
                // Whoever gets "Staff & rights" finds the ranks there - one door is enough.
                .filter(descriptor -> !(descriptor.homePage().equals(TeamHelpPage.RANKS) && viewer.hasPermission(TeamHelpPage.PERMISSION.value())))
                .map(descriptor -> {
                    String name = "Main menu button of " + descriptor.id();
                    return new Entry(descriptor.menuGroup(), descriptor.menuOrder(), descriptor.displayName(),
                            GuiButton.of(contributed.ask(name, () -> item(descriptor), contributed::broken),
                                    contributed.click(name, ctx -> guiPages.get(descriptor.homePage())
                                            .filter(page -> descriptor.opensFor(ctx.viewer())).ifPresent(ctx::open))));
                });
    }

    /** What belongs to no module. */
    private Stream<Entry> ownEntries(Player viewer) {
        List<Entry> own = new ArrayList<>();
        if (findPlayer.available()) {
            own.add(new Entry(MenuGroup.PLAYERS, 11, "Find", new GuiButton(GuiItem.of(Material.SPYGLASS, text("gui.find-player.button"),
                    wrapped("gui.find-player.button-hint")), PLAYERS_PERMISSION, ctx -> findPlayer.ask(ctx.viewer(), () -> this.open(ctx.viewer())))));
        }
        guiPages.get(TeamHelpPage.ID).ifPresent(page -> own.add(new Entry(MenuGroup.SYSTEM, 92, "Team", new GuiButton(
                GuiItem.of(Material.GOLDEN_HELMET, text("team.help.button"), List.of(text("team.help.button-hint"), text("gui.hint.open"))),
                TeamHelpPage.PERMISSION, ctx -> ctx.open(page)))));
        own.add(new Entry(MenuGroup.SYSTEM, 94, "Help", GuiButton.of(GuiItem.of(Material.KNOWLEDGE_BOOK, text("gui.help.button"),
                wrapped("gui.help.button-hint")), ctx -> {
                    ctx.viewer().closeInventory();
                    ctx.viewer().sendMessage(text("gui.help.documentation"));
                    ctx.viewer().performCommand("admin help");
                })));
        return own.stream();
    }

    private static GuiGlass groupGlass(MenuGroup group) {
        return switch (group) {
            case PLAYERS -> GuiGlass.RED;
            case SERVER -> GuiGlass.CYAN;
            case SYSTEM -> GuiGlass.LIGHT_GRAY;
        };
    }

    // --- Row 5: my status -----------------------------------------------------

    private void renderToggles(GuiView view, Player viewer) {
        Component label = text("gui.main-menu.my-status");
        List<GuiButton> buttons = fit(viewer, label, this::switches, GuiLayout.TOOL_RIGHT_3 - GuiLayout.TOOL_LEFT_1);
        if (buttons.isEmpty()) {
            return;
        }
        view.place(GuiLayout.TOOL_LEFT_1, GuiItem.glass(GuiGlass.BLACK, label, List.of()));
        for (int i = 0; i < buttons.size(); i++) {
            view.place(GuiLayout.TOOL_LEFT_2 + i, buttons.get(i), viewer);
        }
    }

    private List<GuiButton> switches(Player viewer) {
        List<GuiButton> buttons = new ArrayList<>();
        for (StatusToggle toggle : toggles.toggles()) {
            GuiItem item = contributed.ask(name(toggle), () -> toggle.permission() == null
                    || viewer.hasPermission(toggle.permission().value()) ? toggleItem(toggle, viewer) : null, () -> null);
            if (item != null) {
                buttons.add(GuiButton.of(item, contributed.click(name(toggle), ctx -> toggle.toggle(ctx, () -> {
                    if (ctx.viewer().isOnline()) {
                        this.open(ctx.viewer());
                    }
                }))));
            }
        }
        return buttons;
    }

    private static String name(StatusToggle toggle) {
        return "Status toggle " + toggle.id();
    }

    private GuiItem toggleItem(StatusToggle toggle, Player viewer) {
        boolean on = toggle.active(viewer);
        return GuiItem.of(on ? Material.LIME_DYE : Material.GRAY_DYE, text(on ? "gui.main-menu.toggle-on" : "gui.main-menu.toggle-off",
                PlainTextComponentSerializer.plainText().serialize(toggle.label(viewer))), toggleLore(toggle, on, toggle.hint(viewer)));
    }

    /**
     * What the switch does, if the language files say so under its id
     * ({@code toggle.<namespace>.<name>.description}), and what a click does -
     * {@code hint} if it does something else than switching it on or off.
     */
    private List<Component> toggleLore(StatusToggle toggle, boolean on, Component hint) {
        String base = "toggle." + toggle.id().replace(':', '.');
        List<Component> lore = new ArrayList<>();
        if (messages.has(MessageKey.of(base + ".description"))) {
            lore.addAll(wrapped(base + ".description"));
        }
        lore.add(hint != null ? hint : text(on ? "gui.hint.switch-off" : "gui.hint.switch-on"));
        return lore;
    }

    /**
     * Name and description come from {@code menu.<namespace>.<module>.name}/
     * {@code .description} when the active locale (or an extension's bundled
     * defaults) has them, otherwise from the descriptor's own English text.
     */
    private GuiItem item(ModuleDescriptor descriptor) {
        Material material = descriptor.icon() != null ? framework.icons().resolve(descriptor.icon()) : Material.PAPER;
        String base = "menu." + descriptor.id().key().namespace() + "." + descriptor.id().key().name();
        Component name = localizedOr(base + ".name", descriptor.displayName()).colorIfAbsent(NamedTextColor.GOLD);
        Component description = localizedOr(base + ".description", descriptor.description()).colorIfAbsent(NamedTextColor.GRAY);
        return GuiItem.of(material, name, List.of(description, text("gui.hint.open")));
    }

    private Component localizedOr(String key, String fallback) {
        MessageKey messageKey = MessageKey.of(key);
        return messages.has(messageKey) ? ComponentMessages.render(messages.get(messageKey)) : Component.text(fallback);
    }
}
