package dev.universaladmin.modules.ranks.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.ranks.RankTexts;
import dev.universaladmin.modules.ranks.RanksPermissions;
import dev.universaladmin.modules.ranks.RanksSettings;
import dev.universaladmin.modules.ranks.RightsVersion;
import dev.universaladmin.modules.ranks.StaffDirectory;
import dev.universaladmin.modules.ranks.StaffRank;
import dev.universaladmin.modules.ranks.StaffRecord;
import dev.universaladmin.modules.ranks.action.RankActions;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin} → Ranks: who has which rank, since when and where it comes
 * from. Nothing here gives a rank to anybody - that is the permission
 * plugin's job, and the book says how.
 */
public final class RanksPage extends AbstractListGuiPage<RanksPage.Row> {

    public static final GuiPageId ID = GuiPageId.core("ranks.home");

    private final StaffDirectory staff;
    private final NetworkService network;
    private final ActionExecutor actions;
    private final TaskScheduler scheduler;
    private final SettingsService settings;
    private final Predicate<PermissionNode> exists;

    /** @param exists whether a permission is there on this server, for those of the extensions */
    public RanksPage(GuiFramework framework, MessageService messages, TaskScheduler scheduler, StaffDirectory staff,
            NetworkService network, ActionExecutor actions, SettingsService settings, Predicate<PermissionNode> exists) {
        super(ID, framework, messages, scheduler);
        this.staff = staff;
        this.network = network;
        this.actions = actions;
        this.scheduler = scheduler;
        this.settings = settings;
        this.exists = exists;
    }

    /** @param removable whether a click strikes them off: the viewer may, and nothing says they still have the rank */
    record Row(StaffDirectory.Member member, boolean removable) {
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, RanksPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("ranks.gui.title");
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        Player viewer = context.viewer();
        List<Component> lore = new ArrayList<>(List.of(text("ranks.gui.how-1"), text("ranks.gui.how-2"), Component.empty(),
                text("ranks.gui.how-owner"), text("ranks.gui.how-why-1"), text("ranks.gui.how-why-2"), Component.empty()));
        for (StaffRank rank : StaffRank.values()) {
            lore.add(text("ranks.gui.how-rank", label(rank), rank.node().value()));
        }
        lore.add(Component.empty());
        lore.add(text("ranks.gui.how-click"));
        context.view().place(GuiLayout.TOOL_LEFT_1,
                GuiButton.of(GuiItem.of(Material.WRITABLE_BOOK, text("ranks.gui.how"), lore), click -> explain(click.viewer())), viewer);
        context.view().place(GuiLayout.TOOL_LEFT_2, operators());
        RightsVersion version = RanksSettings.rightsVersion(settings);
        List<Component> advice = Stream.concat(RankTexts.advice(messages, staff).stream(),
                RankTexts.olderRights(messages, version, exists).stream()).map(ComponentMessages::render).toList();
        if (!advice.isEmpty()) {
            context.view().place(GuiLayout.TOOL_LEFT_3, GuiItem.of(Material.BELL, text("ranks.gui.advice"), advice));
        }
        List<Component> extensions = RankTexts.inExtensions(messages, version, exists).stream().map(ComponentMessages::render).toList();
        if (!extensions.isEmpty()) {
            context.view().place(GuiLayout.TOOL_RIGHT_2,
                    GuiItem.of(Material.ENDER_CHEST, extensions.getFirst(), extensions.subList(1, extensions.size())));
        }
        context.view().place(GuiLayout.TOOL_RIGHT_3, GuiItem.playerHead(viewer,
                text("ranks.gui.own", MessageService.markup(RankTexts.standing(messages, staff.standing(viewer.getUniqueId())))), List.of()));
    }

    /** Only shown: the protection is switched in the file, out of reach of whoever may change settings in the game. */
    private GuiItem operators() {
        List<Component> lines = RankTexts.operators(messages, settings.get(RanksSettings.PROTECT_OPERATORS)).stream()
                .map(ComponentMessages::render).toList();
        return GuiItem.of(Material.SHIELD, lines.getFirst(), lines.subList(1, lines.size()));
    }

    private Object label(StaffRank rank) {
        return MessageService.markup(RankTexts.standing(messages, rank.standing()));
    }

    /** The commands in the chat: from there a click copies them into the input line. */
    private void explain(Player viewer) {
        viewer.closeInventory();
        viewer.sendMessage(text("ranks.how.header"));
        viewer.sendMessage(text("ranks.list.how-owner", StaffRank.OWNER.node().value()));
        viewer.sendMessage(text("ranks.list.how-why"));
        viewer.sendMessage(text("ranks.how.team"));
        for (StaffRank rank : List.of(StaffRank.ADMIN, StaffRank.MODERATOR, StaffRank.HELPER)) {
            viewer.sendMessage(text("ranks.how.command", rank.node().value(), label(rank)));
        }
    }

    @Override
    protected CompletableFuture<List<Row>> loadItems(Player viewer) {
        boolean mayForget = viewer.hasPermission(RanksPermissions.FORGET.value());
        return CompletableFuture.completedFuture(staff.members().stream()
                .map(member -> new Row(member, mayForget && staff.outdated(member.playerId()) != StaffDirectory.Outdated.NOTHING)).toList());
    }

    @Override
    protected GuiItem render(Row row) {
        throw new UnsupportedOperationException("Not everybody may know who is online");
    }

    @Override
    protected GuiItem render(Row row, Player viewer) {
        StaffDirectory.Member member = row.member();
        List<Component> lore = new ArrayList<>();
        lore.add(text("ranks.gui.standing", MessageService.markup(RankTexts.standing(messages, member.standing()))));
        for (StaffRecord entry : member.records()) {
            if (network.enabled()) {
                lore.add(Component.empty());
                lore.add(text("ranks.gui.server", RankTexts.server(entry),
                        MessageService.markup(RankTexts.standing(messages, entry.standing()))));
            }
            lore.add(text("ranks.gui.source", RankTexts.source(messages, entry.standing())));
            lore.add(text("ranks.gui.since", RankTexts.day(entry.knownSince())));
            lore.add(text("ranks.gui.confirmed", RankTexts.day(entry.confirmedAt())));
        }
        if (row.removable()) {
            lore.add(Component.empty());
            lore.add(text("ranks.gui.forget-hint"));
        }
        return GuiItem.playerHead(viewer, new PlayerRef(member.playerId(), member.name()), text("ranks.gui.entry", member.name()), lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, Row row) {
        if (!row.removable()) {
            return;
        }
        PlayerRef player = new PlayerRef(row.member().playerId(), row.member().name());
        ConfirmationDialog.ask(text("ranks.gui.forget", player.name()))
                .line(text("ranks.gui.forget-confirm-1"))
                .line(text("ranks.gui.forget-confirm-2"))
                .danger(ConfirmationDialog.DangerLevel.WARNING)
                .confirmLabel(text("ranks.gui.forget-yes"))
                .open(context.viewer(), framework, messages, confirm -> GuiActions.runAndReport(actions, scheduler, messages,
                        confirm.viewer(), RankActions.FORGET, player, null, () -> this.open(confirm.viewer())));
    }
}
