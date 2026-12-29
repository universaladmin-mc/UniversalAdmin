package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentNumbers;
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
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Full detail of one {@link Punishment} plus, if it's still active, a
 * revoke button (Unban/Unmute/Remove Warning) gated on the matching
 * permission - ephemeral, built fresh per click with the punishment baked
 * in via the constructor, never registered in {@code GuiRegistry} (same
 * pattern as {@code AuditLogDetailPage}).
 */
public final class PunishmentDetailPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("moderation.detail");

    private static final int NOTES_SLOT = 10;
    private static final int INFO_SLOT = 13;
    private static final int REVOKE_SLOT = 16;

    private final ModerationGuiContext ctx;
    private final Punishment punishment;
    /** Whose punishments this is one of, {@code null} if it was opened from those of everybody. */
    private final PlayerRef target;

    PunishmentDetailPage(ModerationGuiContext ctx, Punishment punishment, PlayerRef target) {
        super(ID, ctx.framework(), ctx.messages(), 3);
        this.ctx = ctx;
        this.punishment = punishment;
        this.target = target;
    }

    @Override
    protected Component title(Player viewer) {
        return text("moderation.gui.detail.title");
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        view.place(INFO_SLOT, info(viewer, null));
        WarningNotices.receipts(ctx.services(), List.of(punishment)).thenAccept(receipts -> {
            if (receipts.containsKey(punishment.id())) {
                ctx.scheduler().runOnMainThread(() -> view.place(INFO_SLOT, info(viewer, receipts.get(punishment.id()))));
            }
        });
        if (viewer.hasPermission(ModerationPermissions.NOTES.value()) && !viewer.getUniqueId().equals(punishment.targetId())) {
            ctx.punishmentNotes().ifPresent(notes -> view.place(NOTES_SLOT, GuiButton.of(
                    GuiItem.of(Material.WRITABLE_BOOK, text("moderation.punishment.gui.notes"),
                            List.of(text("moderation.punishment.gui.notes-lore"))),
                    click -> click.open(new PunishmentNotesPage(ctx.framework(), messages, ctx.scheduler(), notes, ctx.actionExecutor(),
                            ctx.settings(), punishment))), viewer));
        }

        RevokeAction revoke = revokeActionFor();
        if (revoke != null && viewer.hasPermission(revoke.permission.value())) {
            GuiButton button = GuiButton.of(GuiItem.of(Material.LIME_WOOL, text(revoke.labelKey)), this::revoke)
                    .against(revoke.actionId, ActionTarget.player(punishment.targetId(), punishment.targetLastKnownName()));
            view.place(REVOKE_SLOT, punishment.actorId() == null ? button
                    : button.undoing(revoke.actionId, ActionTarget.player(punishment.actorId(), punishment.actorName())), viewer);
        }
    }

    /** @param receipt whether the player has seen the warning, {@code null} while or if that is not known */
    private GuiItem info(Player viewer, NoticeReceipt receipt) {
        List<Component> lore = new ArrayList<>(detailLore(viewer));
        String seen = WarningNotices.describe(receipt, punishment, "moderation.gui.detail.seen", messages, ctx.settings());
        if (!seen.isEmpty()) {
            lore.add(ComponentMessages.render(seen));
        }
        return GuiItem.of(Material.PAPER, Component.text(
                ModerationFormat.typeName(punishment, messages) + PunishmentNumbers.suffix(punishment), NamedTextColor.GOLD), lore);
    }

    private List<Component> detailLore(Player viewer) {
        String reason = punishment.reason() == null || punishment.reason().isBlank()
                ? messages.get(MessageKey.of("common.none"))
                : punishment.reason();
        String template = ctx.templates().find(punishment.template())
                .map(PunishmentTemplate::name).orElse(punishment.template());
        return List.of(
                text("moderation.gui.detail.field-target", ModerationFormat.targetName(
                        punishment, viewer, target, viewer.hasPermission(ModerationPermissions.ADDRESSES.value()), messages)),
                text("moderation.gui.detail.field-reason", reason),
                template == null ? Component.empty() : text("moderation.gui.detail.field-template", template),
                text("moderation.gui.detail.field-actor", punishment.actorName()),
                text("moderation.gui.detail.field-created", ModerationFormat.instant(punishment.createdAt(), ctx.settings())),
                text("moderation.gui.detail.field-expires", ModerationFormat.expiry(punishment.expiresAt(), ctx.settings(), messages)),
                punishment.isActiveAt(Instant.now()) ? text("moderation.gui.detail.status-active") : text("moderation.gui.detail.status-inactive"),
                punishment.revokedAt() == null
                        ? Component.empty()
                        : text("moderation.gui.detail.revoked", ModerationFormat.instant(punishment.revokedAt(), ctx.settings()), punishment.revokedBy()));
    }

    private void revoke(GuiClickContext clickCtx) {
        RevokeAction revoke = revokeActionFor();
        if (revoke == null) {
            return;
        }
        Player viewer = clickCtx.viewer();
        ModerationGuiActions.runAction(ctx, viewer, target, revoke.actionId, revoke.input, () -> clickCtx.back());
    }

    private RevokeAction revokeActionFor() {
        return revokeActionFor(punishment);
    }

    /** What lifts {@code punishment} and no other one of the player, {@code null} if it is not in force. */
    public static RevokeAction revokeActionFor(Punishment punishment) {
        if (!punishment.isActiveAt(Instant.now())) {
            return null;
        }
        return switch (punishment.type()) {
            case BAN, TEMP_BAN, IP_BAN -> new RevokeAction(
                    ModerationActionIds.UNBAN, new UnbanInput(punishment.targetId(), punishment.id()),
                    ModerationPermissions.UNBAN, "moderation.gui.detail.unban");
            case MUTE, TEMP_MUTE -> new RevokeAction(
                    ModerationActionIds.UNMUTE, new UnmuteInput(punishment.targetId(), punishment.id()),
                    ModerationPermissions.UNMUTE, "moderation.gui.detail.unmute");
            case WARN -> new RevokeAction(
                    ModerationActionIds.REMOVE_WARN, new RemoveWarnInput(punishment.id(), punishment.targetId()),
                    ModerationPermissions.REMOVE_WARN, "moderation.gui.detail.remove-warn");
            case FREEZE -> new RevokeAction(
                    ModerationActionIds.UNFREEZE, new UnfreezeInput(punishment.targetId(), punishment.id()),
                    ModerationPermissions.UNFREEZE, "moderation.gui.detail.unfreeze");
            case KICK -> null;
        };
    }

    public record RevokeAction(ActionId actionId, Object input, PermissionNode permission, String labelKey) {
    }
}
