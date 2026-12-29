package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentNumbers;
import dev.universaladmin.modules.moderation.PunishmentQuery;
import dev.universaladmin.modules.moderation.PunishmentState;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Kind;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Standing;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The punishment list, newest first: one page for all of them, which starts
 * with another filter depending on where it is opened from, and can be
 * narrowed down further with {@link PunishmentFilterPage}. Every page is read
 * from the database on its own, so the list goes back to the first punishment
 * there is.
 *
 * <p>Built for the click that opens it: an instance belongs to one viewer and
 * remembers what they set, so "back" finds the list as it was left.
 */
public final class PunishmentListPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("moderation.list");

    private static final int SEARCH_LENGTH = 40;

    private final ModerationGuiContext ctx;
    /** What the list was opened with. */
    private final PunishmentFilter start;
    private PunishmentFilter filter;
    /** Counted from 0. */
    private int page;

    PunishmentListPage(ModerationGuiContext ctx, PunishmentFilter start) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.start = start;
        this.filter = start;
    }

    /** Everything {@code target} was ever punished for. */
    public static PunishmentListPage forTarget(ModerationGuiContext ctx, PlayerRef target) {
        return new PunishmentListPage(ctx, PunishmentFilter.NONE.about(target));
    }

    /** The warnings of {@code target} that count. */
    static PunishmentListPage warningsForTarget(ModerationGuiContext ctx, PlayerRef target) {
        return new PunishmentListPage(ctx, PunishmentFilter.NONE.about(target).of(Kind.WARNINGS).standing(Standing.IN_FORCE));
    }

    PunishmentFilter filter() {
        return filter;
    }

    /**
     * Whoever may only take warnings back gets here from the page of one
     * player: they see what they can take back, and cannot look at anything
     * else from here.
     */
    @Override
    protected boolean mayOpen(Player viewer) {
        return seesEverything(viewer) || start.onlyWarningsInForceOfOnePlayer() && hasOneOf(viewer, ModerationPermissions.REMOVE_WARN);
    }

    private static boolean seesEverything(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.VIEW);
    }

    /** From now on the list shows this, from its beginning: page 3 of the last filter means nothing in another one. */
    void use(PunishmentFilter next) {
        filter = next;
        page = 0;
    }

    @Override
    protected Component title(Player viewer) {
        Component kind = text("moderation.gui.list.title." + (filter.kind() == Kind.ALL && filter.standing() == Standing.IN_FORCE
                ? "in-force" : filter.kind().name().toLowerCase(Locale.ROOT)));
        return filter.player() == null ? kind : kind.append(Component.text(" - " + filter.player().name()));
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        if (seesEverything(viewer)) {
            placeFilterButtons(view, viewer);
        } else if (!filter.equals(start)) {
            // Set while they were still allowed to.
            use(start);
        }
        placeholder(view, GuiItem.of(framework.icons().loading(), text("gui.loading")));

        load(viewer)
                .whenComplete((loaded, error) -> ctx.scheduler().runOnMainThread(() -> {
                    if (!view.isOpenFor(viewer)) {
                        return;
                    }
                    if (error != null) {
                        placeholder(view, GuiItem.of(framework.icons().error(), text("gui.error")));
                    } else if (loaded.items().isEmpty() && page > 0) {
                        // Somebody lifted what was on the last page.
                        page = 0;
                        this.open(viewer);
                    } else {
                        show(view, viewer, loaded);
                    }
                }));
    }

    private record Loaded(List<Punishment> items, int total) {

        private static final Loaded NOTHING = new Loaded(List.of(), 0);
    }

    private CompletableFuture<Loaded> load(Player viewer) {
        if (filter.staff() != null && PlayerNames.isNickTo(viewer, filter.staff())) {
            // Who punishes does so under the real name: a list by the nick would say whose it is.
            return CompletableFuture.completedFuture(Loaded.NOTHING);
        }
        PunishmentQuery query = filter.query(GuiLayout.contentSize(), page * GuiLayout.contentSize())
                .findingAddresses(seesAddresses(viewer))
                .knowing(PlayerNames.nicksTo(viewer));
        return ctx.punishmentService().history(query).thenCombine(ctx.punishmentService().count(query), Loaded::new);
    }

    private void show(GuiView view, Player viewer, Loaded loaded) {
        view.clearContentArea();
        if (loaded.items().isEmpty()) {
            placeholder(view, filter.equals(start)
                    ? nothingHere(text("moderation.gui.list.empty"), text("moderation.gui.list.empty-hint"))
                    : nothingHere(text("moderation.gui.list.empty-filtered"), text("moderation.gui.list.empty-filtered-hint")));
        }
        for (int i = 0; i < loaded.items().size(); i++) {
            Punishment punishment = ModerationFormat.asKnown(loaded.items().get(i), viewer, filter.player());
            GuiItem item = entry(punishment, seesAddresses(viewer));
            view.place(GuiLayout.contentSlot(i), GuiButton.of(item, click -> click.open(new PunishmentDetailPage(ctx, punishment))), viewer);
        }
        placePaging(view, viewer, loaded.total());
    }

    private static boolean seesAddresses(Player viewer) {
        return viewer.hasPermission(ModerationPermissions.ADDRESSES.value());
    }

    private GuiItem entry(Punishment punishment, boolean seesAddresses) {
        Instant now = Instant.now();
        Component name = Component.text(PunishmentTexts.name(punishment, messages) + PunishmentNumbers.suffix(punishment) + " - "
                + ModerationFormat.targetName(punishment, seesAddresses, messages), PunishmentTexts.colour(punishment, now));
        List<Component> lore = new ArrayList<>(PunishmentTexts.stateLines(punishment, messages, now));
        lore.addAll(wrapped("moderation.gui.list.reason", PunishmentTexts.reason(punishment, messages)));
        lore.add(text("moderation.gui.list.by", punishment.actorName(), Dates.dateTime(messages, punishment.createdAt())));
        if (punishment.server() != null) {
            lore.add(text("moderation.gui.list.server", punishment.server()));
        }
        lore.add(text("gui.hint.open"));
        return GuiItem.of(PunishmentTexts.material(punishment.type()), name, lore)
                .glint(punishment.type() != PunishmentType.WARN && PunishmentState.of(punishment, now) == PunishmentState.IN_FORCE);
    }

    private void placeFilterButtons(GuiView view, Player viewer) {
        List<String> parts = PunishmentFilterPage.parts(messages, filter);
        view.place(GuiLayout.TOOL_LEFT_1, GuiButton.of(GuiItem.of(Material.HOPPER, parts.isEmpty() ? text("moderation.gui.list.filter.open")
                        : text("moderation.gui.list.filter.active", String.join(", ", parts)), wrapped("moderation.gui.list.filter.open-hint"))
                        .glint(!parts.isEmpty()),
                click -> click.open(new PunishmentFilterPage(ctx, this))), viewer);
        GuiButton clear = GuiButton.of(GuiItem.of(Material.BARRIER, text("moderation.gui.list.filter.clear")), click -> {
            use(start);
            this.open(click.viewer());
        });
        view.place(GuiLayout.TOOL_LEFT_2, filter.equals(start) ? clear.unavailable(text("gui.filter.not-set")) : clear, viewer);
        boolean inForce = filter.standing() == Standing.IN_FORCE;
        view.place(GuiLayout.TOOL_LEFT_3, GuiButton.of(GuiSwitch.item(messages, inForce, text("moderation.gui.list.only-in-force"), List.of()), click -> {
            use(filter.standing(inForce ? Standing.ANY : Standing.IN_FORCE));
            this.open(click.viewer());
        }), viewer);
        view.place(GuiLayout.TOOL_RIGHT_1, GuiButton.of(GuiItem.of(Material.SPYGLASS, filter.text() == null ? text("moderation.gui.list.search")
                        : text("moderation.gui.list.searching", filter.text()), wrapped("moderation.gui.list.search-hint")).glint(filter.text() != null),
                click -> askForText(click.viewer())), viewer);
    }

    private void askForText(Player viewer) {
        GuiTextInput.request(viewer, text("moderation.gui.list.search"), text("moderation.gui.list.search-prompt"),
                filter.text() == null ? "" : filter.text().substring(0, Math.min(SEARCH_LENGTH, filter.text().length())),
                text("gui.search.submit"), text("gui.cancel"),
                typed -> {
                    use(filter.searching(typed));
                    this.open(viewer);
                },
                () -> this.open(viewer));
    }

    private void placePaging(GuiView view, Player viewer, int total) {
        int last = Math.max(0, (total - 1) / GuiLayout.contentSize());
        turn(view, viewer, GuiLayout.PREVIOUS_PAGE_SLOT, framework.icons().previousPage(), "gui.previous-page", page > 0, -1);
        view.place(GuiLayout.PAGE_INDICATOR_SLOT, GuiItem.of(framework.icons().pageIndicator(), text("gui.page-indicator", page + 1, last + 1),
                List.of(text("moderation.gui.list.total", total))));
        turn(view, viewer, GuiLayout.NEXT_PAGE_SLOT, framework.icons().nextPage(), "gui.next-page", page < last, 1);
    }

    private void turn(GuiView view, Player viewer, int slot, Material icon, String label, boolean possible, int by) {
        if (possible) {
            view.place(slot, GuiButton.of(GuiItem.of(icon, text(label)), click -> {
                page += by;
                this.open(click.viewer());
            }), viewer);
        } else {
            view.clear(slot);
        }
    }

    private void placeholder(GuiView view, GuiItem item) {
        view.clearContentArea();
        view.place(GuiLayout.CENTER_SLOT, item);
    }
}
