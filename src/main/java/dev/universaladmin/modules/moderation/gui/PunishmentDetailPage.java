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
import dev.universaladmin.localization.Dates;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentQuery;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.PunishmentState;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.RemoveWarnInput;
import dev.universaladmin.modules.moderation.action.UnbanInput;
import dev.universaladmin.modules.moderation.action.UnfreezeInput;
import dev.universaladmin.modules.moderation.action.UnmuteInput;
import dev.universaladmin.modules.moderation.templates.PunishmentTemplate;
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
 * One {@link Punishment}: what it is and what became of it, the player and
 * who punished them - a click opens their profile -, the player's other
 * punishments, and what lifts it. Built for the click that opens it.
 */
public final class PunishmentDetailPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("moderation.detail");

    // 10 is for what staff write down about it.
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

    @Override
    protected Component title(Player viewer) {
        return text("moderation.gui.detail.title", target.name());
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
        view.place(INFO_SLOT, GuiItem.of(PunishmentTexts.material(punishment.type()),
                Component.text(PunishmentTexts.name(punishment, messages), PunishmentTexts.colour(punishment, now)), lore(now)));

        GuiButton.ClickHandler profile = profile(viewer, target);
        new PlayerHead(ctx.services(), ctx.scheduler()).place(view, TARGET_SLOT, viewer, target, online(viewer, target.id()),
                List.of(), profile == null ? List.of() : List.of(text("moderation.gui.detail.open-profile")), profile);
        placeStaff(view, viewer);
        placeOthers(view, viewer);
        placeRevoke(view, viewer, now);
    }

    private List<Component> lore(Instant now) {
        List<Component> lore = new ArrayList<>(PunishmentTexts.stateLines(punishment, messages, now));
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
        return lore;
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
        GuiButton all = new GuiButton(GuiItem.of(Material.WRITTEN_BOOK, text("moderation.gui.detail.all", target.name())), ModerationPermissions.VIEW,
                click -> click.open(PunishmentListPage.forTarget(ctx, target)));
        view.place(OTHERS_SLOT, all, viewer);
        ctx.punishmentService().count(PunishmentQuery.forTarget(target.id(), 1)).thenAccept(count -> ctx.scheduler().runOnMainThread(() -> {
            if (view.isOpenFor(viewer)) {
                view.place(OTHERS_SLOT, all.withItem(GuiItem.of(Material.WRITTEN_BOOK,
                        text("moderation.gui.detail.all-count", target.name(), count)).amount(count)), viewer);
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
        RevokeAction revoke = revoke();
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
        Question.ask(viewer, framework, messages, ctx.settings(), ConfirmationDialog.ask(text("moderation.gui.moderate.unban-question", target.name()))
                .icon(Material.LIME_DYE)
                .line(text("moderation.gui.moderate.lift-lore", PunishmentTexts.name(punishment, messages), PunishmentTexts.reason(punishment, messages),
                        punishment.actorName()))
                .confirmLabel(text(revoke.labelKey())), lift);
    }

    private RevokeAction revoke() {
        return switch (punishment.type()) {
            case BAN, TEMP_BAN, IP_BAN -> new RevokeAction(
                    ModerationActionIds.UNBAN, new UnbanInput(punishment.targetId()), ModerationPermissions.UNBAN, "moderation.gui.moderate.unban");
            case MUTE, TEMP_MUTE -> new RevokeAction(
                    ModerationActionIds.UNMUTE, new UnmuteInput(punishment.targetId()), ModerationPermissions.UNMUTE, "moderation.gui.moderate.unmute");
            case WARN -> new RevokeAction(ModerationActionIds.REMOVE_WARN, new RemoveWarnInput(punishment.id(), punishment.targetId()),
                    ModerationPermissions.REMOVE_WARN, "moderation.gui.detail.remove-warn");
            case FREEZE -> new RevokeAction(
                    ModerationActionIds.UNFREEZE, new UnfreezeInput(punishment.targetId()), ModerationPermissions.UNFREEZE, "moderation.gui.moderate.unfreeze");
            case KICK -> null;
        };
    }

    private record RevokeAction(ActionId actionId, Object input, PermissionNode permission, String labelKey) {
    }
}
