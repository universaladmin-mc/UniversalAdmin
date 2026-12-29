package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.PunishmentQuery;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.UnfreezeInput;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The punish row of a player's profile: with a template, warn, mute, kick,
 * ban and freeze (unfreeze while they are frozen). The same form as on the
 * punish page; afterwards the page it was opened from is shown again.
 */
public final class ModerationQuickEntry implements PlayerMenuEntry {

    private static final String PREFIX = "core:moderation.quick.";

    private final ModerationGuiContext ctx;
    /** {@code null} for the templates. */
    private final PunishKind kind;
    private final Predicate<UUID> frozen;
    private final int order;

    private ModerationQuickEntry(ModerationGuiContext ctx, PunishKind kind, Predicate<UUID> frozen, int order) {
        this.ctx = ctx;
        this.kind = kind;
        this.frozen = frozen;
        this.order = order;
    }

    /** The row's buttons before "Everything about punishing"; {@code frozen} tells whether a player is frozen right now. */
    public static List<PlayerMenuEntry> all(ModerationGuiContext ctx, Predicate<UUID> frozen) {
        List<PlayerMenuEntry> entries = new ArrayList<>();
        entries.add(new ModerationQuickEntry(ctx, null, frozen, 1));
        int order = 2;
        for (PunishKind kind : List.of(PunishKind.WARN, PunishKind.MUTE, PunishKind.KICK, PunishKind.BAN, PunishKind.FREEZE)) {
            entries.add(new ModerationQuickEntry(ctx, kind, frozen, order++));
        }
        return List.copyOf(entries);
    }

    /** The player's punishment history, in the profile's "view" row. */
    public static PlayerMenuEntry history(ModerationGuiContext ctx) {
        return new PlayerMenuEntry() {
            @Override
            public String id() {
                return "core:moderation.history";
            }

            @Override
            public int order() {
                return 20;
            }

            @Override
            public PlayerMenuGroup group() {
                return PlayerMenuGroup.VIEW;
            }

            @Override
            public PermissionNode permission() {
                return ModerationPermissions.VIEW;
            }

            @Override
            public GuiItem icon(Player viewer, PlayerRef target) {
                return GuiItem.of(Material.WRITTEN_BOOK, ctx.text("moderation.gui.moderate.history"), List.of(ctx.text("moderation.gui.moderate.history-lore")));
            }

            @Override
            public CompletableFuture<Supplier<GuiItem>> detailedIcon(Player viewer, PlayerRef target) {
                return ctx.punishmentService().count(new PunishmentQuery(target.id(), null, null, 1)).thenApply(count ->
                        () -> GuiItem.of(Material.WRITTEN_BOOK, ctx.text("moderation.gui.moderate.history-count", count),
                                List.of(ctx.text("moderation.gui.moderate.history-lore"))).amount(count));
            }

            @Override
            public void onClick(GuiClickContext context, PlayerRef target) {
                context.open(PunishmentListPage.forTarget(ctx, target));
            }
        };
    }

    @Override
    public String id() {
        return PREFIX + (kind == null ? "template" : kind.key());
    }

    @Override
    public int order() {
        return order;
    }

    @Override
    public PlayerMenuGroup group() {
        return PlayerMenuGroup.MODERATE;
    }

    /** Muting and banning have two permissions, for a while and for ever: {@link #visible} asks for either. */
    @Override
    public PermissionNode permission() {
        return kind == null ? ModerationPermissions.PUNISH : null;
    }

    @Override
    public boolean visible(Player viewer, PlayerRef target) {
        return unfreezes(target) ? viewer.hasPermission(ModerationPermissions.UNFREEZE.value())
                : kind == null || kind.allowedBy(viewer).isPresent();
    }

    @Override
    public Optional<ActionId> action(PlayerRef target) {
        return Optional.of(unfreezes(target) ? ModerationActionIds.UNFREEZE : kind == null ? ModerationActionIds.PUNISH : kind.action(false));
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        if (kind == null) {
            return GuiItem.of(Material.ANVIL, ctx.text("moderation.gui.moderate.template"), List.of(ctx.text("moderation.gui.moderate.template-lore")));
        }
        return unfreezes(target) ? GuiItem.of(kind.material(), ctx.text("moderation.gui.moderate.unfreeze"),
                List.of(ctx.text("moderation.gui.moderate.unfreeze-lore"))).glint(true) : kind.item(ctx);
    }

    @Override
    public GuiButton button(Player viewer, PlayerRef target) {
        // Drawn into the page it is asked for, so its click knows where to come back to.
        GuiButton button = PlayerMenuEntry.super.button(viewer, target);
        if (kind == PunishKind.KICK && !ctx.online(viewer, target)) {
            return button.unavailable(ctx.text("moderation.gui.moderate.not-online"));
        }
        return kind == null && ctx.templates().templates().isEmpty()
                ? button.unavailable(ctx.text("moderation.gui.moderate.no-templates")) : button;
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        Player viewer = context.viewer();
        Runnable back = () -> context.page().open(viewer);
        if (kind == null) {
            TemplatePicker.open(ctx, viewer, target, back);
        } else if (unfreezes(target)) {
            ModerationGuiActions.runAction(ctx, viewer, target, ModerationActionIds.UNFREEZE, new UnfreezeInput(target.id()), back);
        } else {
            PunishForm.open(ctx, viewer, target, kind, back);
        }
    }

    private boolean unfreezes(PlayerRef target) {
        return kind == PunishKind.FREEZE && frozen.test(target.id());
    }
}
