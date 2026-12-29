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
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSession;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * The actor/module/time-range filter menu for {@link AuditLogListPage} - its
 * own success/failure toggle stays a one-click hopper in the list's chrome
 * row (see {@code AuditLogListPage.Filter}); the dimensions here need more
 * than one click to pick, so they get a page of their own instead of
 * crowding the list's chrome. Every choice here is stored into the same
 * {@link GuiSession} {@link AuditLogListPage} reads from (see its
 * {@code ATTR_*} constants) and then hands control straight back to the list
 * via {@link dev.universaladmin.gui.GuiClickContext#back()} - see
 * docs/user/audit-log.md. Ephemeral, never registered in {@code GuiRegistry}.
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
        GuiSession session = context.session();

        placeActorButtons(view, viewer, session);
        placeModuleButtons(view, viewer, session);
        placeTimeRangeButtons(view, viewer, session);
    }

    private void placeActorButtons(GuiView view, Player viewer, GuiSession session) {
        UUID currentActor = session.attribute(AuditLogListPage.ATTR_ACTOR_ID)
                .filter(UUID.class::isInstance).map(UUID.class::cast).orElse(null);
        String currentName = currentActor == null ? messages.get(MessageKey.of("audit.gui.filter.any")) : PlayerNames.of(currentActor);

        view.place(GuiLayout.contentSlot(0), GuiButton.of(
                GuiItem.of(Material.PLAYER_HEAD, text("audit.gui.filter.pick-actor"), List.of(currentLine(currentName))),
                clickCtx -> pickOnlineActor(clickCtx.viewer())), viewer);
        view.place(GuiLayout.contentSlot(1), GuiButton.of(
                GuiItem.of(Material.NAME_TAG, text("audit.gui.filter.enter-actor")),
                clickCtx -> promptActorName(clickCtx.viewer())), viewer);
        if (currentActor != null) {
            view.place(GuiLayout.contentSlot(2), GuiButton.of(
                    GuiItem.of(Material.BARRIER, text("audit.gui.filter.clear-actor")),
                    clickCtx -> {
                        clickCtx.session().removeAttribute(AuditLogListPage.ATTR_ACTOR_ID);
                        showResult(clickCtx);
                    }), viewer);
        }
    }

    private void placeModuleButtons(GuiView view, Player viewer, GuiSession session) {
        String currentModule = session.attribute(AuditLogListPage.ATTR_MODULE)
                .filter(String.class::isInstance).map(String.class::cast).orElse(null);
        String currentName = currentModule == null ? messages.get(MessageKey.of("audit.gui.filter.any"))
                : PlainTextComponentSerializer.plainText().serialize(AuditModules.name(messages, ctx.modules(), currentModule));

        view.place(GuiLayout.contentSlot(9), GuiButton.of(
                GuiItem.of(Material.CHEST, text("audit.gui.filter.pick-module"), List.of(currentLine(currentName))),
                this::pickModule), viewer);
        if (currentModule != null) {
            view.place(GuiLayout.contentSlot(10), GuiButton.of(
                    GuiItem.of(Material.BARRIER, text("audit.gui.filter.clear-module")),
                    clickCtx -> {
                        clickCtx.session().removeAttribute(AuditLogListPage.ATTR_MODULE);
                        showResult(clickCtx);
                    }), viewer);
        }
    }

    private void placeTimeRangeButtons(GuiView view, Player viewer, GuiSession session) {
        view.place(GuiLayout.contentSlot(18), timeRangeButton("audit.gui.filter.time.last-hour", Duration.ofHours(1)), viewer);
        view.place(GuiLayout.contentSlot(19), timeRangeButton("audit.gui.filter.time.last-24h", Duration.ofDays(1)), viewer);
        view.place(GuiLayout.contentSlot(20), timeRangeButton("audit.gui.filter.time.last-7d", Duration.ofDays(7)), viewer);
        view.place(GuiLayout.contentSlot(21), GuiButton.of(
                GuiItem.of(Material.CLOCK, text("audit.gui.filter.time.all-time")),
                clickCtx -> {
                    clickCtx.session().removeAttribute(AuditLogListPage.ATTR_FROM);
                    clickCtx.session().removeAttribute(AuditLogListPage.ATTR_TO);
                    showResult(clickCtx);
                }), viewer);

        boolean timeRangeSet = session.attribute(AuditLogListPage.ATTR_FROM).isPresent() || session.attribute(AuditLogListPage.ATTR_TO).isPresent();
        if (timeRangeSet) {
            view.place(GuiLayout.contentSlot(22), GuiButton.of(
                    GuiItem.of(Material.BARRIER, text("audit.gui.filter.clear-time")),
                    clickCtx -> {
                        clickCtx.session().removeAttribute(AuditLogListPage.ATTR_FROM);
                        clickCtx.session().removeAttribute(AuditLogListPage.ATTR_TO);
                        showResult(clickCtx);
                    }), viewer);
        }
    }

    private GuiButton timeRangeButton(String labelKey, Duration lookback) {
        return GuiButton.of(GuiItem.of(Material.CLOCK, text(labelKey)), clickCtx -> {
            clickCtx.session().setAttribute(AuditLogListPage.ATTR_FROM, Instant.now().minus(lookback));
            clickCtx.session().removeAttribute(AuditLogListPage.ATTR_TO);
            showResult(clickCtx);
        });
    }

    /** Back to the list, at its beginning. */
    private static void showResult(GuiClickContext clickCtx) {
        AuditLogListPage.toFirstPage(clickCtx.session());
        clickCtx.back();
    }

    private void pickOnlineActor(Player viewer) {
        SelectionDialog.open(viewer, framework, messages, ctx.scheduler(),
                text("audit.gui.filter.pick-actor"), onlineActors(viewer),
                p -> GuiItem.playerHead(p, Component.text(p.getName()), List.of()),
                (clickCtx, chosen) -> {
                    clickCtx.session().setAttribute(AuditLogListPage.ATTR_ACTOR_ID, chosen.getUniqueId());
                    showResult(clickCtx);
                });
    }

    /** Vanished staff stay hidden from a viewer who may not see them - as everywhere else. */
    static List<Player> onlineActors(Player viewer) {
        return Bukkit.getOnlinePlayers().stream().<Player>map(player -> player).filter(viewer::canSee).toList();
    }

    private void pickModule(GuiClickContext outerCtx) {
        SelectionDialog.open(outerCtx.viewer(), framework, messages, ctx.scheduler(),
                text("audit.gui.filter.pick-module"), AuditModules.all(ctx.actions()),
                module -> GuiItem.of(Material.CHEST, AuditModules.name(messages, ctx.modules(), module)),
                (clickCtx, chosenModule) -> {
                    clickCtx.session().setAttribute(AuditLogListPage.ATTR_MODULE, chosenModule);
                    showResult(clickCtx);
                });
    }

    /**
     * Resolves the typed name the way the commands do: online, in the
     * server's cache, or in the player directory - never through the blocking
     * network-lookup overload (see docs/architecture/threading.md). Reopens
     * this page itself afterward (not "back"): {@link GuiTextInput} replaces
     * the inventory view with a Paper dialog, so there is no
     * {@link dev.universaladmin.gui.GuiClickContext} to navigate with in its
     * callback - same shape as every other {@code GuiTextInput} caller in
     * this codebase (e.g. {@code WorldProfilePage}).
     */
    private void promptActorName(Player viewer) {
        GuiTextInput.request(viewer, text("audit.gui.filter.enter-actor"), text("audit.gui.filter.enter-actor-label"), "",
                text("gui.confirm"), text("gui.cancel"),
                name -> {
                    Consumer<Optional<PlayerRef>> next = GuiActions.ifStillThere(viewer, found -> showActor(viewer, found));
                    find(ctx.services(), name.trim()).whenComplete((found, error) -> ctx.scheduler().runOnMainThread(
                            () -> next.accept(error == null ? found : Optional.empty())));
                },
                () -> this.open(viewer));
    }

    private void showActor(Player viewer, Optional<PlayerRef> found) {
        if (found.isEmpty()) {
            viewer.sendMessage(text("audit.gui.filter.actor-not-found"));
        } else {
            PlayerNames.remember(found.get().id(), found.get().name());
            GuiSession session = framework.sessions().sessionFor(viewer.getUniqueId());
            session.setAttribute(AuditLogListPage.ATTR_ACTOR_ID, found.get().id());
            AuditLogListPage.toFirstPage(session);
        }
        this.open(viewer);
    }

    static CompletableFuture<Optional<PlayerRef>> find(ServiceRegistry services, String name) {
        Optional<PlayerRef> known = name.isEmpty() ? Optional.empty() : Arguments.knownPlayer(name);
        if (name.isEmpty() || known.isPresent()) {
            return CompletableFuture.completedFuture(known);
        }
        return services.get(PlayerDirectory.class).map(directory -> directory.findByName(name))
                .orElseGet(() -> CompletableFuture.completedFuture(Optional.empty()));
    }

    private Component currentLine(String value) {
        // Rendered as MiniMessage (not Component.text) so the escaped filter
        // value - possibly typed by the viewer - shows as plain text.
        return ComponentMessages.render(messages.get(MessageKey.of("audit.gui.filter.current"), value))
                .colorIfAbsent(NamedTextColor.GRAY);
    }
}
