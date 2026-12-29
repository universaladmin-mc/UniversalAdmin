package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.PlayerHead;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.gui.Question;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentNumbers;
import dev.universaladmin.modules.moderation.PunishmentQuery;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentState;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.WarningNotices;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.RemoveWarnInput;
import dev.universaladmin.modules.moderation.action.UnbanInput;
import dev.universaladmin.modules.moderation.action.UnfreezeInput;
import dev.universaladmin.modules.moderation.action.UnmuteInput;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNotesPage;
import dev.universaladmin.modules.moderation.templates.PunishmentTemplate;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.permission.PermissionNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * One {@link Punishment}: its number, what it is and what became of it, the
 * notes on it, the player and who punished them - a click opens their
 * profile -, the player's other punishments, and what lifts this one. Built
 * for the click that opens it.
 */
public final class PunishmentDetailPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("moderation.detail");

    private static final int NOTES_SLOT = 10;
    private static final int TARGET_SLOT = 11;
    private static final int STAFF_SLOT = 12;
    private static final int INFO_SLOT = 13;
    private static final int OTHERS_SLOT = 14;
    private static final int REVOKE_SLOT = 16;

    private final ModerationGuiContext ctx;
    private final Punishment punishment;
    private final PlayerRef target;

    public PunishmentDetailPage(ModerationGuiContext ctx, Punishment punishment) {
        super(ID, ctx.framework(), ctx.messages(), 3);
        this.ctx = ctx;
        this.punishment = punishment;
        this.target = new PlayerRef(punishment.targetId(), punishment.targetLastKnownName());
    }

    /** Whoever may only take warnings back sees what a warning was for before they do, and no other punishment. */
    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.VIEW)
                || punishment.type() == PunishmentType.WARN && hasOneOf(viewer, ModerationPermissions.REMOVE_WARN);
    }

    @Override
    protected Component title(Player viewer) {
        return text("moderation.gui.detail.title", name(viewer));
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        Instant now = Instant.now();
        view.place(INFO_SLOT, info(now, null));
        WarningNotices.receipts(ctx.services(), List.of(punishment)).thenAccept(receipts -> ctx.scheduler().runOnMainThread(() -> {
            if (receipts.containsKey(punishment.id()) && view.isOpenFor(viewer)) {
                view.place(INFO_SLOT, info(now, receipts.get(punishment.id())));
            }
        }));
        placeNotes(view, viewer);
        placeTarget(view, viewer);
        placeStaff(view, viewer);
        placeOthers(view, viewer);
        placeRevoke(view, viewer, now);
    }

    /** Who was punished, as {@code viewer} may read it: an IP ban without a player is stored under its address. */
    private String name(Player viewer) {
        return ModerationFormat.targetName(punishment, viewer.hasPermission(ModerationPermissions.ADDRESSES.value()), messages);
    }

    /** @param receipt whether the player has seen the warning, {@code null} while or if that is not known */
    private GuiItem info(Instant now, NoticeReceipt receipt) {
        List<Component> lore = new ArrayList<>(PunishmentTexts.stateLines(punishment, messages, now));
        String seen = WarningNotices.describe(receipt, punishment, "moderation.gui.detail.seen", messages,
                time -> Dates.dateTime(messages, time));
        if (!seen.isEmpty()) {
            lore.add(ComponentMessages.render(seen));
        }
        lore.addAll(wrapped("moderation.gui.list.reason", PunishmentTexts.reason(punishment, messages)));
        if (punishment.template() != null) {
            lore.add(text("moderation.gui.detail.template",
                    ctx.templates().find(punishment.template()).map(PunishmentTemplate::name).orElse(punishment.template())));
        }
        lore.add(text("moderation.gui.list.by", punishment.actorName(), Dates.dateTime(messages, punishment.createdAt())));
        if (punishment.expiresAt() != null) {
            lore.add(text("moderation.gui.detail.until", Dates.dateTime(messages, punishment.expiresAt())));
        }
        if (punishment.server() != null) {
            lore.add(text("moderation.gui.list.server", punishment.server()));
        }
        return GuiItem.of(PunishmentTexts.material(punishment.type()), Component.text(
                PunishmentTexts.name(punishment, messages) + PunishmentNumbers.suffix(punishment), PunishmentTexts.colour(punishment, now)), lore);
    }

    /** Not for the player themselves: what the team thinks about a colleague's punishment is not for them to read. */
    private void placeNotes(GuiView view, Player viewer) {
        if (viewer.getUniqueId().equals(target.id())) {
            return;
        }
        ctx.punishmentNotes().ifPresent(notes -> {
            List<Component> lore = wrapped("moderation.punishment.gui.notes-lore");
            GuiButton button = new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("moderation.punishment.gui.notes"), lore),
                    ModerationPermissions.NOTES, click -> click.open(new PunishmentNotesPage(ctx.framework(), messages, ctx.scheduler(), notes,
                            ctx.actionExecutor(), punishment)));
            view.place(NOTES_SLOT, button, viewer);
            if (button.isVisibleTo(viewer)) {
                notes.newest(punishment, PunishmentNotesPage.LIMIT).thenAccept(written -> ctx.scheduler().runOnMainThread(() -> {
                    if (!written.isEmpty() && view.isOpenFor(viewer)) {
                        view.place(NOTES_SLOT, button.withItem(GuiItem.of(Material.WRITABLE_BOOK,
                                text("moderation.punishment.gui.notes-count", written.size()), lore).amount(written.size())), viewer);
                    }
                }));
            }
        });
    }

    private void placeTarget(GuiView view, Player viewer) {
        if (punishment.withoutPlayer()) {
            view.place(TARGET_SLOT, GuiItem.of(Material.COMPASS, Component.text(name(viewer)), wrapped("moderation.gui.detail.no-player")));
            return;
        }
        GuiButton.ClickHandler profile = profile(viewer, target);
        new PlayerHead(ctx.services(), ctx.scheduler()).place(view, TARGET_SLOT, viewer, target, online(viewer, target.id()),
                List.of(), profile == null ? List.of() : List.of(text("moderation.gui.detail.open-profile")), profile);
    }

    private void placeStaff(GuiView view, Player viewer) {
        Component name = text("moderation.gui.detail.by", punishment.actorName());
        if (punishment.actorId() == null) {
            view.place(STAFF_SLOT, GuiItem.of(Material.COMMAND_BLOCK, name));
            return;
        }
        PlayerRef staff = new PlayerRef(punishment.actorId(), punishment.actorName());
        GuiButton.ClickHandler profile = profile(viewer, staff);
        GuiItem head = GuiItem.playerHead(Bukkit.getOfflinePlayer(staff.id()), name,
                profile == null ? List.of() : List.of(text("moderation.gui.detail.open-profile")));
        if (profile == null) {
            view.place(STAFF_SLOT, head);
        } else {
            view.place(STAFF_SLOT, GuiButton.of(head, profile), viewer);
        }
    }

    private void placeOthers(GuiView view, Player viewer) {
        String name = name(viewer);
        GuiButton all = new GuiButton(GuiItem.of(Material.WRITTEN_BOOK, text("moderation.gui.detail.all", name)), ModerationPermissions.VIEW,
                click -> click.open(PunishmentListPage.forTarget(ctx, new PlayerRef(target.id(), name))));
        view.place(OTHERS_SLOT, all, viewer);
        ctx.punishmentService().count(PunishmentQuery.forTarget(target.id(), 1)).thenAccept(count -> ctx.scheduler().runOnMainThread(() -> {
            if (view.isOpenFor(viewer)) {
                view.place(OTHERS_SLOT, all.withItem(GuiItem.of(Material.WRITTEN_BOOK,
                        text("moderation.gui.detail.all-count", name, count)).amount(count)), viewer);
            }
        }));
    }

    private GuiButton.ClickHandler profile(Player viewer, PlayerRef player) {
        return viewer.hasPermission(PlayerTools.VIEW_PROFILE.value())
                ? ctx.services().get(PlayerTools.class).map(tools -> (GuiButton.ClickHandler) click -> tools.openProfile(click, player)).orElse(null) : null;
    }

    private static boolean online(Player viewer, UUID id) {
        Player player = Bukkit.getPlayer(id);
        return player != null && (player.equals(viewer) || viewer.canSee(player));
    }

    /** Stays, grey, once it is over; a kick was over at once, so there never is one. */
    private void placeRevoke(GuiView view, Player viewer, Instant now) {
        RevokeAction revoke = revoke(punishment);
        if (revoke == null) {
            return;
        }
        ActionTarget player = ActionTarget.player(target.id(), target.name());
        GuiButton button = new GuiButton(GuiItem.of(Material.LIME_DYE, text(revoke.labelKey())), revoke.permission(), click -> revoke(click, revoke));
        if (PunishmentState.of(punishment, now) != PunishmentState.IN_FORCE) {
            button = button.unavailable(PunishmentTexts.state(punishment, messages, now));
        } else {
            button = button.against(revoke.actionId(), player);
            if (punishment.actorId() != null) {
                button = button.undoing(revoke.actionId(), ActionTarget.player(punishment.actorId(), punishment.actorName()));
            }
        }
        view.place(REVOKE_SLOT, button, viewer);
    }

    /** Lifting a ban asks first, as on the punish page: the reason and the rest of the time are gone with it. */
    private void revoke(GuiClickContext click, RevokeAction revoke) {
        Player viewer = click.viewer();
        Runnable lift = () -> ModerationGuiActions.runAction(ctx, viewer, revoke.actionId(), revoke.input(), click::back);
        if (!PunishmentService.BANS.contains(punishment.type())) {
            lift.run();
            return;
        }
        Question.ask(viewer, framework, messages, ctx.settings(), ConfirmationDialog
                .ask(text("moderation.gui.detail.unban-question", name(viewer), Long.toString(punishment.id())))
                .icon(Material.LIME_DYE)
                .line(text("moderation.gui.moderate.lift-lore", PunishmentTexts.name(punishment, messages), PunishmentTexts.reason(punishment, messages),
                        punishment.actorName()))
                .confirmLabel(text(revoke.labelKey())), lift);
    }

    /** What lifts {@code punishment} and no other one of the player, {@code null} if it is not in force. */
    public static RevokeAction revokeActionFor(Punishment punishment) {
        return punishment.isActiveAt(Instant.now()) ? revoke(punishment) : null;
    }

    private static RevokeAction revoke(Punishment punishment) {
        return switch (punishment.type()) {
            case BAN, TEMP_BAN, IP_BAN -> new RevokeAction(ModerationActionIds.UNBAN, new UnbanInput(punishment.targetId(), punishment.id()),
                    ModerationPermissions.UNBAN, "moderation.gui.detail.unban");
            case MUTE, TEMP_MUTE -> new RevokeAction(ModerationActionIds.UNMUTE, new UnmuteInput(punishment.targetId(), punishment.id()),
                    ModerationPermissions.UNMUTE, "moderation.gui.detail.unmute");
            case WARN -> new RevokeAction(ModerationActionIds.REMOVE_WARN, new RemoveWarnInput(punishment.id(), punishment.targetId()),
                    ModerationPermissions.REMOVE_WARN, "moderation.gui.detail.remove-warn");
            case FREEZE -> new RevokeAction(ModerationActionIds.UNFREEZE, new UnfreezeInput(punishment.targetId(), punishment.id()),
                    ModerationPermissions.UNFREEZE, "moderation.gui.detail.unfreeze");
            case KICK -> null;
        };
    }

    public record RevokeAction(ActionId actionId, Object input, PermissionNode permission, String labelKey) {
    }
}
