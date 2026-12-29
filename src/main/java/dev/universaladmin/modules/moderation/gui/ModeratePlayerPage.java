package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.PlayerMenuButtons;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.gui.Question;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.UnbanInput;
import dev.universaladmin.modules.moderation.action.UnfreezeInput;
import dev.universaladmin.modules.moderation.action.UnmuteInput;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Everything about punishing one player, in three rows: punish, lift - only
 * what is in force - and look up what there is already. Every button has its
 * own place, so whoever does this all day finds it without reading; what
 * cannot work right now is grey there and says why (ADR 0037). Punishing
 * itself is the {@link PunishForm} or the {@link TemplatePicker}.
 */
public final class ModeratePlayerPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("moderation.moderate-player");

    private static final int PUNISH_ROW = 0;
    private static final int LIFT_ROW = 1;
    private static final int LOOK_ROW = 2;
    /** Behind the label, templates first: they know which step comes next. */
    private static final int TEMPLATE_COLUMN = 1;
    private static final Map<PunishKind, Integer> COLUMNS = Map.of(PunishKind.WARN, 2, PunishKind.MUTE, 3, PunishKind.KICK, 4,
            PunishKind.FREEZE, 5, PunishKind.BAN, 6, PunishKind.IP_BAN, 8);
    /** What other modules know about a player, by the id of their button on the profile. */
    private static final List<String> LOOK_UP = List.of("core:moderation.history", "core:moderation.notes", "core:moderation.alts", "core:reports.about");

    private final ModerationGuiContext ctx;
    private final PlayerRef target;

    public ModeratePlayerPage(ModerationGuiContext ctx, UUID targetId, String targetName) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.target = new PlayerRef(targetId, targetName);
    }

    /**
     * The mute form on its own - for {@code /admin moderate <player> mute},
     * behind the buttons of a chat message. Back to the game when it is done.
     */
    public static void openMuteForm(ModerationGuiContext ctx, Player viewer, UUID targetId, String targetName) {
        if (PunishKind.MUTE.allowedBy(viewer).isEmpty()) {
            new ModeratePlayerPage(ctx, targetId, targetName).open(viewer);
            return;
        }
        PunishForm.open(ctx, viewer, new PlayerRef(targetId, targetName), PunishKind.MUTE, viewer::closeInventory);
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.USE);
    }

    @Override
    protected Component title(Player viewer) {
        return text("moderation.gui.moderate.title", target.name());
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        renderPunish(view, viewer);
        renderLift(view, viewer);
        renderLook(view, viewer);
    }

    private void renderPunish(GuiView view, Player viewer) {
        boolean any = false;
        if (viewer.hasPermission(ModerationPermissions.PUNISH.value())) {
            view.place(GuiRows.slot(PUNISH_ROW, TEMPLATE_COLUMN), template(ctx, target, () -> open(viewer)), viewer);
            any = true;
        }
        for (PunishKind kind : PunishKind.values()) {
            if (kind.allowedBy(viewer).isPresent()) {
                view.place(GuiRows.slot(PUNISH_ROW, COLUMNS.get(kind)), punish(ctx, viewer, target, kind, () -> open(viewer)), viewer);
                any = true;
            }
        }
        if (any) {
            label(view, PUNISH_ROW, GuiGlass.RED, "moderation.gui.moderate.row.punish");
        }
    }

    /** The button of {@code kind} - here and in the profile's row -, grey while it cannot work. */
    static GuiButton punish(ModerationGuiContext ctx, Player viewer, PlayerRef target, PunishKind kind, Runnable back) {
        GuiButton button = new GuiButton(kind.item(ctx),
                kind.allowedBy(viewer).orElse(null), click -> PunishForm.open(ctx, click.viewer(), target, kind, back));
        if (kind == PunishKind.KICK && !ctx.online(viewer, target)) {
            return button.unavailable(ctx.text("moderation.gui.moderate.not-online"));
        }
        if (kind == PunishKind.IP_BAN && !ctx.onlineHere(viewer, target)) {
            return button.unavailable(ctx.text("moderation.gui.moderate.not-here"));
        }
        return button.against(kind.actionFor(viewer), ActionTarget.player(target.id(), target.name()));
    }

    /** The button for a punishment with a template, grey if the server has none. */
    static GuiButton template(ModerationGuiContext ctx, PlayerRef target, Runnable back) {
        GuiButton button = new GuiButton(GuiItem.of(Material.ANVIL, ctx.text("moderation.gui.moderate.template"),
                List.of(ctx.text("moderation.gui.moderate.template-lore"))), ModerationPermissions.PUNISH,
                click -> TemplatePicker.open(ctx, click.viewer(), target, back));
        return ctx.templates().templates().isEmpty() ? button.unavailable(ctx.text("moderation.gui.moderate.no-templates"))
                : button.against(ModerationActionIds.PUNISH, ActionTarget.player(target.id(), target.name()));
    }

    /** What is in force is read from the database, so this row is filled in after the page is drawn. */
    private void renderLift(GuiView view, Player viewer) {
        List<PermissionNode> any = List.of(ModerationPermissions.UNBAN, ModerationPermissions.UNMUTE, ModerationPermissions.UNFREEZE,
                ModerationPermissions.REMOVE_WARN);
        if (any.stream().noneMatch(permission -> viewer.hasPermission(permission.value()))) {
            return;
        }
        label(view, LIFT_ROW, GuiGlass.LIME, "moderation.gui.moderate.row.lift");
        view.place(GuiRows.slot(LIFT_ROW, 1), GuiItem.glass(GuiGlass.GRAY, text("gui.loading"), List.of()));
        String locale = LocaleScope.current();
        ctx.punishmentService().inForce(target.id(), Set.of(PunishmentType.values())).whenComplete((punishments, error) ->
                ctx.scheduler().runOnMainThread(() -> LocaleScope.run(locale, () -> {
                    if (view.isOpenFor(viewer)) {
                        view.clear(GuiRows.slot(LIFT_ROW, 1));
                        placeLift(view, viewer, error == null ? punishments : null);
                    }
                })));
    }

    private void placeLift(GuiView view, Player viewer, List<Punishment> inForce) {
        if (inForce == null) {
            view.place(GuiRows.slot(LIFT_ROW, 1), GuiItem.of(framework.icons().error(), text("gui.error")));
            return;
        }
        List<Punishment> bans = inForce.stream().filter(punishment -> PunishmentService.BANS.contains(punishment.type())).toList();
        List<Punishment> mutes = inForce.stream().filter(Punishment::isMute).toList();
        List<Punishment> freezes = inForce.stream().filter(punishment -> punishment.type() == PunishmentType.FREEZE).toList();
        List<Punishment> warnings = inForce.stream().filter(punishment -> punishment.type() == PunishmentType.WARN).toList();
        if (inForce.isEmpty()) {
            view.place(GuiRows.slot(LIFT_ROW, 1), GuiItem.glass(GuiGlass.GRAY, text("moderation.gui.moderate.nothing-in-force"),
                    List.of(text("moderation.gui.moderate.nothing-in-force-hint"))));
            return;
        }
        boolean any = lift(view, viewer, 1, bans, "unban", ModerationPermissions.UNBAN, ModerationActionIds.UNBAN, () -> askUnban(viewer, bans));
        any |= lift(view, viewer, 2, mutes, "unmute", ModerationPermissions.UNMUTE, ModerationActionIds.UNMUTE,
                () -> run(viewer, ModerationActionIds.UNMUTE, new UnmuteInput(target.id())));
        any |= lift(view, viewer, 3, freezes, "unfreeze", ModerationPermissions.UNFREEZE, ModerationActionIds.UNFREEZE,
                () -> run(viewer, ModerationActionIds.UNFREEZE, new UnfreezeInput(target.id())));
        if (!warnings.isEmpty()) {
            // One warning at a time: which one is chosen in the list, and taken back on its page.
            view.place(GuiRows.slot(LIFT_ROW, 4), new GuiButton(GuiItem.of(Material.BOOK, text("moderation.gui.moderate.removewarn", warnings.size()),
                    List.of(text("moderation.gui.moderate.removewarn-lore"))).amount(warnings.size()), ModerationPermissions.REMOVE_WARN,
                    click -> click.open(PunishmentListPage.warningsForTarget(ctx, target)))
                    .against(ModerationActionIds.REMOVE_WARN, actionTarget()), viewer);
            any |= viewer.hasPermission(ModerationPermissions.REMOVE_WARN.value());
        }
        if (!any) {
            view.place(GuiRows.slot(LIFT_ROW, 1), GuiItem.glass(GuiGlass.GRAY, text("moderation.gui.moderate.nothing-to-lift"),
                    GuiLore.wrap(text("moderation.gui.moderate.nothing-to-lift-hint"))));
        }
    }

    /**
     * Lifts all of {@code punishments} at once, so whoever may not undo one of their issuers' decisions may not lift any.
     *
     * @return whether there is a button now
     */
    private boolean lift(GuiView view, Player viewer, int column, List<Punishment> punishments, String key, PermissionNode permission,
            ActionId action, Runnable onClick) {
        if (punishments.isEmpty()) {
            return false;
        }
        GuiButton button = new GuiButton(GuiItem.of(Material.LIME_DYE, text("moderation.gui.moderate." + key),
                PunishmentTexts.inForce(punishments, messages)), permission, click -> onClick.run())
                .against(action, actionTarget());
        for (Punishment punishment : punishments) {
            if (punishment.actorId() != null) {
                button = button.undoing(action, ActionTarget.player(punishment.actorId(), punishment.actorName()));
            }
        }
        view.place(GuiRows.slot(LIFT_ROW, column), button, viewer);
        return button.isVisibleTo(viewer);
    }

    /** The reason and the rest of the time are gone with the ban, so one click is not enough. */
    private void askUnban(Player viewer, List<Punishment> bans) {
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text("moderation.gui.moderate.unban-question", target.name()))
                .icon(Material.LIME_DYE)
                .confirmLabel(text("moderation.gui.moderate.unban"));
        PunishmentTexts.inForce(bans, messages).forEach(question::line);
        Question.ask(viewer, framework, messages, ctx.settings(), question,
                () -> run(viewer, ModerationActionIds.UNBAN, new UnbanInput(target.id())));
    }

    private void run(Player viewer, ActionId action, Object input) {
        ModerationGuiActions.runAction(ctx, viewer, action, input, () -> open(viewer));
    }

    private void renderLook(GuiView view, Player viewer) {
        PlayerMenuButtons buttons = new PlayerMenuButtons(messages, ctx.scheduler());
        boolean any = false;
        for (PlayerMenuEntry entry : ctx.playerMenu().entries()) {
            int position = LOOK_UP.indexOf(entry.id());
            if (position >= 0 && entry.visible(viewer, target) && entry.button(viewer, target).isVisibleTo(viewer)) {
                buttons.place(view, GuiRows.slot(LOOK_ROW, 1 + position), entry, viewer, target);
                any = true;
            }
        }
        Consumer<PlayerTools> profile = tools -> view.place(GuiRows.slot(LOOK_ROW, 1 + LOOK_UP.size()),
                new GuiButton(GuiItem.of(Material.NAME_TAG, text("moderation.gui.moderate.profile", target.name())), PlayerTools.VIEW_PROFILE,
                        click -> tools.openProfile(click, target)), viewer);
        if (viewer.hasPermission(PlayerTools.VIEW_PROFILE.value()) && ctx.services().get(PlayerTools.class).isPresent()) {
            ctx.services().get(PlayerTools.class).ifPresent(profile);
            any = true;
        }
        if (any) {
            label(view, LOOK_ROW, GuiGlass.LIGHT_BLUE, "moderation.gui.moderate.row.look");
        }
    }

    private void label(GuiView view, int row, GuiGlass glass, String key) {
        view.place(GuiRows.slot(row, 0), GuiItem.glass(glass, text(key), List.of()));
    }

    private ActionTarget actionTarget() {
        return ActionTarget.player(target.id(), target.name());
    }
}
