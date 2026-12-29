package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.LocaleScope;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * What the audit log shows: a row each for who did it, whom it was done to,
 * what it was about and when. A click leads back to the list, which then
 * shows it; the parts add up. Never registered in {@code GuiRegistry}, only
 * {@link AuditLogListPage} opens it.
 */
public final class AuditLogFilterPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("audit-log.filter");

    private final AuditLogGuiContext ctx;

    public AuditLogFilterPage(AuditLogGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected Component title(Player viewer) {
        return text("audit.gui.filter.page-title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        AuditLogFilter filter = AuditLogFilter.of(context.session());

        List<GuiButton> who = players(filter.who(), "audit.gui.filter.who", player -> filter.by(player));
        who.add(2, GuiButton.of(GuiItem.playerHead(viewer, text("audit.gui.filter.myself"), List.of()),
                click -> show(click, filter.by(new PlayerRef(viewer.getUniqueId(), viewer.getName())))));
        GuiRows.place(view, viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("audit.gui.filter.row.who"), who);
        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIGHT_BLUE, text("audit.gui.filter.row.whom"),
                players(filter.whom(), "audit.gui.filter.whom", player -> filter.about(player)));

        GuiRows.place(view, viewer, 2, 0, GuiGlass.PURPLE, text("audit.gui.filter.row.what"), List.of(
                GuiButton.of(GuiItem.of(filter.module() == null ? Material.CHEST : AuditIcons.module(filter.module()),
                        filter.module() == null ? text("audit.gui.filter.area-all")
                                : AuditModules.name(messages, ctx.modules(), filter.module()),
                        List.of(text("gui.hint.choose"))).glint(filter.module() != null), click -> pickModule(click, filter)),
                all(filter.module() != null, filter.in(null)),
                GuiButton.of(GuiSwitch.item(messages, filter.failuresOnly(), text("audit.gui.filter.only-failures"),
                        wrapped("audit.gui.filter.only-failures-hint")), click -> show(click, filter.onlyFailures(!filter.failuresOnly())))));

        List<GuiButton> when = new ArrayList<>();
        for (AuditLogFilter.Period period : new AuditLogFilter.Period[] {AuditLogFilter.Period.TODAY, AuditLogFilter.Period.YESTERDAY,
                AuditLogFilter.Period.WEEK, AuditLogFilter.Period.ALL}) {
            when.add(GuiButton.of(GuiItem.of(Material.CLOCK, text("audit.gui.filter.time." + period.name().toLowerCase(Locale.ROOT)))
                    .glint(filter.period() == period), click -> show(click, filter.during(period))));
        }
        GuiRows.place(view, viewer, 3, 0, GuiGlass.YELLOW, text("audit.gui.filter.row.when"), when);
    }

    /** Type a name, pick from who is online, or everybody again - for the one who did it as for the one it was done to. */
    private List<GuiButton> players(PlayerRef current, String key, Function<PlayerRef, AuditLogFilter> with) {
        List<GuiButton> buttons = new ArrayList<>();
        Component name = current == null ? text(key + "-all") : text(key, current.name());
        List<Component> lore = List.of(text("audit.gui.filter.type-hint"));
        buttons.add(GuiButton.of(current == null ? GuiItem.of(Material.NAME_TAG, name, lore)
                : GuiItem.playerHead(Bukkit.getOfflinePlayer(current.id()), name, lore), click -> askForName(click, key, with)));
        buttons.add(GuiButton.of(GuiItem.of(Material.PLAYER_HEAD, text("audit.gui.filter.online"), List.of(text("gui.hint.choose"))),
                click -> pickOnline(click, key, with)));
        buttons.add(all(current != null, with.apply(null)));
        return buttons;
    }

    private GuiButton all(boolean set, AuditLogFilter without) {
        GuiButton button = GuiButton.of(GuiItem.of(Material.BARRIER, text("audit.gui.filter.everything")), click -> show(click, without));
        return set ? button : button.unavailable(text("audit.gui.filter.not-set"));
    }

    /** Back to the list, at its beginning. */
    private static void show(GuiClickContext click, AuditLogFilter filter) {
        filter.use(click.session());
        click.back();
    }

    private void pickOnline(GuiClickContext click, String key, Function<PlayerRef, AuditLogFilter> with) {
        SelectionDialog.open(click.viewer(), framework, messages, ctx.scheduler(), text(key + "-title"), onlinePlayers(click.viewer()),
                player -> GuiItem.playerHead(player, Component.text(PlayerNames.of(player.getUniqueId()), NamedTextColor.WHITE), List.of()),
                (choice, player) -> show(choice, with.apply(new PlayerRef(player.getUniqueId(), PlayerNames.of(player.getUniqueId())))));
    }

    /** Vanished staff stay hidden from a viewer who may not see them - as everywhere else. */
    static List<Player> onlinePlayers(Player viewer) {
        return Bukkit.getOnlinePlayers().stream().<Player>map(player -> player).filter(viewer::canSee).toList();
    }

    private void pickModule(GuiClickContext click, AuditLogFilter filter) {
        SelectionDialog.open(click.viewer(), framework, messages, ctx.scheduler(),
                text("audit.gui.filter.area-title"), AuditModules.all(ctx.actions()),
                module -> GuiItem.of(AuditIcons.module(module), AuditModules.name(messages, ctx.modules(), module)).glint(module.equals(filter.module())),
                (choice, module) -> show(choice, filter.in(module)));
    }

    private void askForName(GuiClickContext click, String key, Function<PlayerRef, AuditLogFilter> with) {
        Player viewer = click.viewer();
        GuiTextInput.request(viewer, text(key + "-title"), text("audit.gui.filter.name"), "",
                text("gui.search.submit"), text("gui.cancel"),
                typed -> {
                    String name = typed.trim();
                    Consumer<Optional<PlayerRef>> next = GuiActions.ifStillThere(viewer,
                            found -> LocaleScope.run(messages.localeOf(viewer), () -> named(click, name, found, with)));
                    find(ctx.services(), name).whenComplete((found, error) -> ctx.scheduler().runOnMainThread(
                            () -> next.accept(error == null ? found : Optional.empty())));
                },
                () -> this.open(viewer));
    }

    private void named(GuiClickContext click, String name, Optional<PlayerRef> found, Function<PlayerRef, AuditLogFilter> with) {
        if (found.isEmpty()) {
            click.viewer().sendMessage(text("audit.gui.filter.nobody", name));
            this.open(click.viewer());
        } else {
            PlayerNames.remember(found.get().id(), found.get().name());
            show(click, with.apply(found.get()));
        }
    }

    /** By the whole name, the way the commands do: online, in the server's cache, or in the player directory. */
    static CompletableFuture<Optional<PlayerRef>> find(ServiceRegistry services, String name) {
        Optional<PlayerRef> known = name.isEmpty() ? Optional.empty() : Arguments.knownPlayer(name);
        if (name.isEmpty() || known.isPresent()) {
            return CompletableFuture.completedFuture(known);
        }
        return services.get(PlayerDirectory.class).map(directory -> directory.findByName(name))
                .orElseGet(() -> CompletableFuture.completedFuture(Optional.empty()));
    }
}
