package dev.universaladmin.modules.reports.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.MorePlayerButtonsPage;
import dev.universaladmin.gui.PlayerHead;
import dev.universaladmin.gui.PlayerMenuButtons;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.gui.Question;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportComment;
import dev.universaladmin.modules.reports.ReportNames;
import dev.universaladmin.modules.reports.ReportQueue;
import dev.universaladmin.modules.reports.ReportsPermissions;
import dev.universaladmin.modules.reports.action.HandleReportActions;
import dev.universaladmin.modules.reports.action.ReportActionIds;
import dev.universaladmin.modules.reports.action.TeleportToReportAction;
import dev.universaladmin.modules.reports.action.UpdateReportAction;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.player.Whereabouts;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * One report, with everything there is to do about it: on the left whom it is
 * about and who handles it, beside it what was reported and by whom, the way
 * there, the punish row of the profile, and what can be done with the report
 * itself. Every button has its own place ({@link ReportPlaces}). Closing one
 * leads to the next open report; the arrows below go through all of them.
 *
 * <p>Whoever punished the reported player is asked once, on coming back here,
 * whether that settles the report.
 */
final class ReportDetailPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("reports.detail");

    /** Open reports to go through; whoever has more waiting has another problem. */
    private static final int QUEUE = 500;
    private static final int COMMENTS_SHOWN = 3;
    /** Of a comment, in the hover text. */
    private static final int COMMENT_SHOWN = 120;
    /** Of a reason, in the name of an item. */
    private static final int SHORT = 40;
    /** Of a note on a closed report. */
    private static final int MAX_NOTE = 512;

    private final ReportsGuiContext ctx;
    private final long reportId;
    private final PlayerRef about;

    ReportDetailPage(ReportsGuiContext ctx, long reportId) {
        this(ctx, reportId, null);
    }

    /** @param about whose reports the viewer is looking through, {@code null} for everybody's */
    ReportDetailPage(ReportsGuiContext ctx, long reportId, PlayerRef about) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.reportId = reportId;
        this.about = about;
    }

    private record Loaded(Optional<Report> report, ReportQueue queue, List<ReportComment> comments) {
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ReportsPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("reports.gui.detail.title", String.valueOf(reportId));
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        view.place(GuiLayout.CENTER_SLOT, GuiItem.of(framework.icons().loading(), text("gui.loading")));
        ctx.reports().find(reportId)
                .thenCombine(ctx.reports().waiting(QUEUE), (report, waiting) -> new Loaded(report, new ReportQueue(waiting), List.of()))
                .thenCombine(ctx.comments().of(reportId), (loaded, comments) -> new Loaded(loaded.report(), loaded.queue(), comments))
                .whenComplete((loaded, error) -> ctx.scheduler().runOnMainThread(() -> {
                    if (!view.isOpenFor(viewer)) {
                        return;
                    }
                    if (error != null || loaded.report().isEmpty()) {
                        view.place(GuiLayout.CENTER_SLOT,
                                GuiItem.of(framework.icons().error(), text(error != null ? "gui.error" : "reports.gui.detail.not-found")));
                        return;
                    }
                    Report report = ReportNames.asKnown(loaded.report().get(), viewer, about);
                    ctx.visits().opened(viewer.getUniqueId(), report);
                    Optional<ActionResult.Success<?>> punished = mayClose(viewer, report)
                            ? ctx.visits().takePunishment(viewer.getUniqueId(), reportId) : Optional.empty();
                    if (punished.isPresent()) {
                        askToClose(viewer, report, punished.get());
                    } else {
                        view.clearContentArea();
                        new Drawing(view, viewer, report, loaded).draw();
                    }
                }));
    }

    private boolean mayClose(Player viewer, Report report) {
        return viewer.hasPermission(ReportsPermissions.MANAGE.value()) && report.status().isOpen()
                && (report.handlerId() == null || report.handlerId().equals(viewer.getUniqueId()))
                && !ctx.reports().isTheirOwn(report, viewer.getUniqueId());
    }

    /** The profile buttons that make sense for {@code target} right now - the same ones their profile shows. */
    static List<PlayerMenuEntry> offered(List<PlayerMenuEntry> entries, Player viewer, PlayerRef target, boolean targetOnline) {
        return entries.stream().filter(ReportPlaces::belongsHere)
                .filter(entry -> (targetOnline || !entry.requiresOnline()) && entry.visible(viewer, target)).toList();
    }

    /** One rendering: what the many small methods below have in common. */
    private final class Drawing {

        private final GuiView view;
        private final Player viewer;
        private final Report report;
        private final ReportQueue queue;
        private final List<ReportComment> comments;
        private final PlayerRef target;
        private final Optional<PlayerTools> tools = ctx.services().get(PlayerTools.class);
        private final boolean here;
        private final Optional<NetworkPlayer> elsewhere;

        Drawing(GuiView view, Player viewer, Report report, Loaded loaded) {
            this.view = view;
            this.viewer = viewer;
            this.report = report;
            this.queue = loaded.queue();
            this.comments = loaded.comments();
            this.target = new PlayerRef(report.targetId(), report.targetName());
            this.here = Whereabouts.here(viewer, target).isPresent();
            this.elsewhere = here ? Optional.empty() : Whereabouts.elsewhere(viewer, ctx.network(), target);
        }

        void draw() {
            what();
            ways();
            entries();
            handling();
            neighbours();
            GuiRows.label(view, ReportPlaces.REPORT_LABEL, GuiGlass.BLUE, text("reports.gui.detail.row.report"));
            GuiRows.label(view, ReportPlaces.GO_LABEL, GuiGlass.CYAN, text("reports.gui.detail.row.go"));
            GuiRows.label(view, ReportPlaces.PUNISH_LABEL, GuiGlass.RED, text("reports.gui.detail.row.punish"));
            GuiRows.label(view, ReportPlaces.HANDLE_LABEL, GuiGlass.ORANGE, text("reports.gui.detail.row.handle"));
        }

        // --- What was reported, about whom, by whom ----------------------------------

        private void what() {
            new PlayerHead(ctx.services(), ctx.scheduler()).place(view, ReportPlaces.TARGET, viewer, target, here || elsewhere.isPresent(),
                    List.of(text("reports.gui.detail.reported")), profileHint(), profile(target));
            view.place(ReportPlaces.REASON, reason());
            view.place(ReportPlaces.STATUS, status());

            PlayerRef reporter = new PlayerRef(report.reporterId(), report.reporterName());
            placeReporter(reporter, text("reports.gui.detail.reporter", reporter.name()));
            ctx.reports().tallyBy(reporter.id()).thenAccept(tally -> onScreen(() -> placeReporter(reporter,
                    text("reports.gui.detail.reporter-tally", reporter.name(), tally.all(), tally.confirmed()))));

            GuiItem others = GuiItem.of(Material.BELL, text("reports.gui.detail.about", target.name()));
            view.place(ReportPlaces.MORE_REPORTS, others);
            ctx.reports().tallyAbout(target.id()).thenAccept(tally -> onScreen(() -> {
                int more = tally.all() - 1;
                GuiButton button = GuiButton.of(GuiItem.of(Material.BELL, text("reports.gui.detail.more-about", more, target.name())).amount(more),
                        click -> click.open(new ReportListPage(ctx, target)));
                view.place(ReportPlaces.MORE_REPORTS, more > 0 ? button : button.withItem(others).unavailable(text("reports.gui.detail.only-one")), viewer);
            }));
        }

        private void placeReporter(PlayerRef reporter, Component name) {
            GuiItem head = GuiItem.playerHead(viewer, reporter, name, profileHint());
            GuiButton.ClickHandler open = profile(reporter);
            if (open == null) {
                view.place(ReportPlaces.REPORTER, head);
            } else {
                view.place(ReportPlaces.REPORTER, GuiButton.of(head, open), viewer);
            }
        }

        private GuiItem reason() {
            List<Component> lore = new ArrayList<>();
            if (report.reason().length() > SHORT) {
                lore.addAll(GuiLore.wrap(Component.text(report.reason(), NamedTextColor.WHITE)));
                lore.add(Component.empty());
            }
            lore.add(text("reports.gui.field.created", Dates.dateTime(messages, report.createdAt()), ctx.ago(report.createdAt())));
            if (report.server() != null) {
                lore.add(text("reports.gui.field.server", report.server()));
            }
            if (report.hasLocation()) {
                lore.add(text("reports.gui.field.location", report.world(),
                        Long.toString(Math.round(report.x())), Long.toString(Math.round(report.y())), Long.toString(Math.round(report.z()))));
            }
            return GuiItem.of(Material.PAPER, text("reports.gui.detail.reason", shortened(report.reason(), SHORT)), lore);
        }

        private GuiItem status() {
            List<Component> lore = report.resolution() == null ? List.of()
                    : GuiLore.wrap(text("reports.gui.field.resolution", report.resolution()));
            return GuiItem.of(ReportListPage.iconFor(report.status()), text("reports.gui.detail.status").append(ctx.state(report)), lore);
        }

        // --- Going there and looking ---------------------------------------------------

        private void ways() {
            GuiButton toPlace = new GuiButton(GuiItem.of(Material.COMPASS, text("reports.gui.detail.teleport-location"),
                    report.server() == null ? List.of() : List.of(text("reports.gui.field.server", report.server()))),
                    ReportsPermissions.MANAGE, click -> teleport(click.viewer(), false));
            view.place(ReportPlaces.TO_PLACE, report.hasLocation() ? toPlace : toPlace.unavailable(text("reports.gui.detail.no-location")), viewer);

            GuiButton toPlayer = new GuiButton(GuiItem.of(Material.ENDER_PEARL, text("reports.gui.detail.teleport-target"),
                    elsewhere.map(player -> List.of(text("reports.gui.field.server", player.server()))).orElse(List.of())),
                    ReportsPermissions.MANAGE, click -> teleport(click.viewer(), true));
            view.place(ReportPlaces.TO_PLAYER, here || elsewhere.isPresent() ? toPlayer
                    : toPlayer.unavailable(text("reports.gui.detail.offline")), viewer);

            tools.ifPresent(player -> {
                Component missing = elsewhere.map(found -> text("reports.gui.detail.elsewhere", found.server()))
                        .orElseGet(() -> text("reports.gui.detail.offline"));
                GuiButton inventory = new GuiButton(GuiItem.of(Material.CHEST, text("reports.gui.detail.inventory")),
                        PlayerTools.VIEW_INVENTORY, click -> player.openInventory(click, target));
                view.place(ReportPlaces.INVENTORY, here ? inventory : inventory.unavailable(missing), viewer);
                GuiButton bring = new GuiButton(GuiItem.of(Material.FISHING_ROD, text("reports.gui.detail.bring")), PlayerTools.TELEPORT, click -> {
                    click.close();
                    player.bring(click.viewer(), target);
                    wayBack(click.viewer());
                });
                view.place(ReportPlaces.BRING, here ? bring : bring.unavailable(missing), viewer);
            });
        }

        // --- What the other modules offer for the reported player -------------------------

        private void entries() {
            PlayerMenuButtons buttons = new PlayerMenuButtons(messages, ctx.scheduler());
            List<PlayerMenuEntry> others = new ArrayList<>();
            for (PlayerMenuEntry entry : offered(ctx.playerMenu().entries(), viewer, target, here)) {
                OptionalInt place = ReportPlaces.of(entry);
                if (place.isPresent()) {
                    buttons.place(view, place.getAsInt(), entry, viewer, target);
                } else if (entry.permission() == null || viewer.hasPermission(entry.permission().value())) {
                    others.add(entry);
                }
            }
            if (others.size() == 1) {
                buttons.place(view, ReportPlaces.OTHERS, others.get(0), viewer, target);
            } else if (!others.isEmpty()) {
                view.place(ReportPlaces.OTHERS, MorePlayerButtonsPage.button(framework, messages, ctx.scheduler(), target, others), viewer);
            }
        }

        // --- The report itself -------------------------------------------------------------

        private void handling() {
            view.place(ReportPlaces.TAKE, handled(take()), viewer);
            List<Player> receivers = receivers();
            GuiButton give = new GuiButton(GuiItem.of(Material.PLAYER_HEAD, text("reports.gui.detail.give")), ReportsPermissions.MANAGE,
                    click -> give(click.viewer(), receivers));
            view.place(ReportPlaces.GIVE, handled(receivers.isEmpty() ? give.unavailable(text("reports.gui.detail.give-nobody")) : give), viewer);
            view.place(ReportPlaces.COMMENT, comments(), viewer);
            view.place(ReportPlaces.RESOLVE, handled(new GuiButton(GuiItem.of(Material.LIME_CONCRETE, text("reports.gui.detail.resolve"),
                    wrapped("reports.gui.detail.resolve-lore")), ReportsPermissions.MANAGE,
                    click -> askForNote(click, report, UpdateReportAction.Kind.RESOLVE))), viewer);
            view.place(ReportPlaces.REJECT, handled(new GuiButton(GuiItem.of(Material.LIGHT_GRAY_CONCRETE, text("reports.gui.detail.reject"),
                    wrapped("reports.gui.detail.reject-lore")), ReportsPermissions.MANAGE,
                    click -> askForNote(click, report, UpdateReportAction.Kind.REJECT))), viewer);
        }

        /** Greyed out where it is not for the viewer to do, or too late. */
        private GuiButton handled(GuiButton button) {
            if (!report.status().isOpen()) {
                return button.unavailable(text("reports.gui.detail.closed"));
            }
            return ctx.reports().isTheirOwn(report, viewer.getUniqueId()) ? button.unavailable(text("reports.action.about-yourself")) : button;
        }

        private GuiButton take() {
            if (report.handlerId() == null) {
                return new GuiButton(GuiItem.of(Material.NAME_TAG, text("reports.gui.detail.claim"), wrapped("reports.gui.detail.claim-lore")),
                        ReportsPermissions.MANAGE, click -> run(click.viewer(), ReportActionIds.CLAIM, new UpdateReportAction.Input(reportId, null)));
            }
            if (report.handlerId().equals(viewer.getUniqueId())) {
                return new GuiButton(GuiItem.of(Material.NAME_TAG, text("reports.gui.detail.release"), wrapped("reports.gui.detail.release-lore"))
                        .glint(true), ReportsPermissions.MANAGE, click -> run(click.viewer(), ReportActionIds.RELEASE, reportId));
            }
            Component title = text("reports.gui.detail.take-over", report.handlerName());
            return new GuiButton(GuiItem.of(Material.NAME_TAG, title), ReportsPermissions.MANAGE,
                    click -> Question.ask(click.viewer(), framework, messages, ctx.settings(), ConfirmationDialog.ask(title).icon(Material.NAME_TAG)
                                    .line(text("reports.gui.detail.take-over-line", report.handlerName(), ctx.ago(report.updatedAt())))
                                    .confirmLabel(text("reports.gui.detail.take-over-confirm")),
                            () -> run(click.viewer(), ReportActionIds.CLAIM, new UpdateReportAction.Input(reportId, null))));
        }

        /** Who could go on with it: on this server, allowed to, visible to the viewer, and not the one it is about. */
        private List<Player> receivers() {
            List<Player> receivers = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (!player.equals(viewer) && !player.getUniqueId().equals(report.handlerId()) && viewer.canSee(player)
                        && player.hasPermission(ReportsPermissions.MANAGE.value()) && !ctx.reports().isTheirOwn(report, player.getUniqueId())) {
                    receivers.add(player);
                }
            }
            return receivers;
        }

        /**
         * The last ones at a glance; a click reads all of them, or writes the
         * first. Not for whoever the report is about: not even that there are any.
         */
        private GuiButton comments() {
            if (ctx.reports().isTheirOwn(report, viewer.getUniqueId())) {
                return new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("reports.gui.detail.comments-of-others")), ReportsPermissions.MANAGE,
                        click -> { }).unavailable(text("reports.gui.detail.comments-about-you"));
            }
            if (comments.isEmpty()) {
                return new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("reports.gui.comments.write"), wrapped("reports.gui.comments.hint")),
                        ReportsPermissions.MANAGE,
                        click -> ReportCommentsPage.write(ctx, click.viewer(), reportId, () -> ReportDetailPage.this.open(click.viewer())));
            }
            List<Component> lore = new ArrayList<>();
            for (ReportComment comment : comments.subList(Math.max(0, comments.size() - COMMENTS_SHOWN), comments.size())) {
                lore.addAll(GuiLore.wrap(text("reports.gui.detail.comment-line", comment.authorName(), ctx.ago(comment.createdAt()),
                        shortened(comment.text(), COMMENT_SHOWN))));
            }
            lore.add(text("reports.gui.detail.comments-hint"));
            return GuiButton.of(GuiItem.of(Material.WRITABLE_BOOK, text("reports.gui.detail.comments", comments.size()), lore).amount(comments.size()),
                    click -> click.open(new ReportCommentsPage(ctx, report)));
        }

        // --- The other open reports --------------------------------------------------------

        private void neighbours() {
            neighbour(ReportPlaces.PREVIOUS, queue.before(report), "reports.gui.detail.previous");
            neighbour(ReportPlaces.NEXT, queue.after(report), "reports.gui.detail.next");
            int position = queue.position(reportId);
            view.place(ReportPlaces.POSITION, GuiItem.of(framework.icons().pageIndicator(), position > 0
                    ? text("reports.gui.detail.position", position, queue.waiting().size())
                    : text("reports.gui.detail.position-closed", queue.waiting().size())));
        }

        /** In place of this one - "back" still leads to where the first one was opened from. */
        private void neighbour(int slot, Optional<Report> other, String key) {
            GuiButton button = GuiButton.of(GuiItem.of(Material.ARROW, other.map(next -> text(key, Long.toString(next.id()), ReportNames.target(next, viewer)))
                    .orElseGet(() -> text(key + "-none"))), click -> other.ifPresent(next -> new ReportDetailPage(ctx, next.id()).open(click.viewer())));
            view.place(slot, other.isPresent() ? button : button.unavailable(text("reports.gui.detail.no-other")), viewer);
        }

        // --- Helpers ------------------------------------------------------------------------

        private GuiButton.ClickHandler profile(PlayerRef player) {
            return mayOpenProfile() ? click -> tools.ifPresent(found -> found.openProfile(click, player)) : null;
        }

        private List<Component> profileHint() {
            return mayOpenProfile() ? List.of(text("reports.gui.detail.open-profile")) : List.of();
        }

        private boolean mayOpenProfile() {
            return tools.isPresent() && viewer.hasPermission(PlayerTools.VIEW_PROFILE.value());
        }

        private void onScreen(Runnable draw) {
            ctx.scheduler().runOnMainThread(() -> {
                if (view.isOpenFor(viewer)) {
                    draw.run();
                }
            });
        }
    }

    private static String shortened(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length).stripTrailing() + "...";
    }

    // --- Clicks -----------------------------------------------------------------------------

    private void give(Player viewer, List<Player> receivers) {
        SelectionDialog.open(viewer, framework, messages, ctx.scheduler(), text("reports.gui.detail.give-title", Long.toString(reportId)), receivers,
                player -> GuiItem.playerHead(player, Component.text(PlayerNames.shownTo(viewer, player), NamedTextColor.GOLD), List.of(text("reports.gui.detail.give-hint"))),
                (click, player) -> run(viewer, ReportActionIds.ASSIGN,
                        new HandleReportActions.AssignInput(reportId, new PlayerRef(player.getUniqueId(), PlayerNames.shownTo(viewer, player)))));
    }

    private void askForNote(GuiClickContext click, Report report, UpdateReportAction.Kind kind) {
        Component title = text(kind == UpdateReportAction.Kind.RESOLVE ? "reports.gui.detail.resolve" : "reports.gui.detail.reject");
        GuiForm.builder(title)
                .text("note", text("reports.gui.detail.prompt-note", report.targetName()), "", MAX_NOTE)
                .open(click.viewer(), title, text("gui.cancel"), response -> close(click, report, kind, response.textOrNull("note")),
                        () -> this.open(click.viewer()));
    }

    /** The punishment as the note: what came of the report is then in one place. */
    private void askToClose(Player viewer, Report report, ActionResult.Success<?> punished) {
        Component did = punished.messageKey() == null ? Component.empty()
                : ComponentMessages.render(messages.get(punished.messageKey(), punished.messageArgs().toArray()));
        String text = PlainTextComponentSerializer.plainText().serialize(did);
        String note = text.isBlank() ? null : text.substring(0, Math.min(text.length(), MAX_NOTE));
        ConfirmationDialog.ask(text("reports.gui.close.title", Long.toString(reportId)))
                .icon(Material.LIME_CONCRETE)
                .line(did)
                .line(text("reports.gui.close.line"))
                .confirmLabel(text("reports.gui.close.yes"))
                .cancelLabel(text("reports.gui.close.no"))
                .open(viewer, framework, messages, click -> close(click, report, UpdateReportAction.Kind.RESOLVE, note));
    }

    private void close(GuiClickContext click, Report report, UpdateReportAction.Kind kind, String note) {
        ActionId id = kind == UpdateReportAction.Kind.RESOLVE ? ReportActionIds.RESOLVE : ReportActionIds.REJECT;
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, click.viewer(), about, id,
                new UpdateReportAction.Input(reportId, note), null, () -> goOn(click, report));
    }

    /**
     * To the next open report - or back to where the viewer came from, if there is none left for them. Whoever came
     * by command stays: on a page that says how the report ended, also if somebody else closed it first.
     */
    private void goOn(GuiClickContext click, Report done) {
        Player viewer = click.viewer();
        Consumer<ReportQueue> next = GuiActions.ifStillThere(viewer, queue -> {
            Optional<Report> toDo = queue.toDoAfter(done, viewer.getUniqueId(), report -> ctx.reports().isTheirOwn(report, viewer.getUniqueId()));
            if (queue.position(reportId) == 0 && toDo.isPresent()) {
                new ReportDetailPage(ctx, toDo.get().id()).open(viewer);
            } else if (queue.position(reportId) == 0 && click.canGoBack()) {
                click.back();
            } else {
                this.open(viewer);
            }
        });
        ctx.reports().waiting(QUEUE).whenComplete((waiting, error) ->
                ctx.scheduler().runOnMainThread(() -> next.accept(new ReportQueue(error != null ? List.of() : waiting))));
    }

    private <I> void run(Player viewer, ActionId id, I input) {
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, viewer, about, id, input, null, () -> this.open(viewer));
    }

    private void teleport(Player viewer, boolean toTarget) {
        viewer.closeInventory();
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, viewer, about,
                ReportActionIds.TELEPORT, new TeleportToReportAction.Input(reportId, toTarget), null, () -> wayBack(viewer));
    }

    /** The menu is closed after a teleport; a line in chat leads back to the report. */
    private void wayBack(Player viewer) {
        viewer.sendMessage(ctx.text("reports.back-link", Long.toString(reportId))
                .clickEvent(ClickEvent.runCommand("/admin reports view " + reportId)));
    }
}
