package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.FindPlayer;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRegistry;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Kind;
import dev.universaladmin.modules.moderation.gui.PunishmentFilter.Standing;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The Moderation module's main page, a row per question: whom to punish, what
 * is in force and what was before - each tile the same
 * {@link PunishmentListPage} with another filter, and with its number -, and
 * what the viewer has switched on for themselves (vanish, staff mode,
 * godmode, collision).
 */
public final class ModerationHomePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("moderation.home");

    /** Owned by the Players module; without it there is nobody to pick. */
    private static final GuiPageId ONLINE_PLAYERS = GuiPageId.core("players.online");

    private static final int PUNISH_ROW = 0;
    private static final int LOOK_ROW = 1;
    private static final int OWN_ROW = 3;

    private static final PunishmentFilter IN_FORCE = PunishmentFilter.NONE.standing(Standing.IN_FORCE);

    private final ModerationGuiContext ctx;
    private final GuiRegistry pages;
    private final FindPlayer findPlayer;

    public ModerationHomePage(ModerationGuiContext ctx, GuiRegistry pages) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.pages = pages;
        this.findPlayer = new FindPlayer(ctx.framework(), ctx.messages(), ctx.scheduler(), ctx.services());
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.USE);
    }

    @Override
    protected Component title(Player viewer) {
        return text("moderation.gui.home.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        if (findPlayer.available()) {
            pages.get(ONLINE_PLAYERS).ifPresent(online -> view.place(GuiRows.slot(PUNISH_ROW, 1),
                    new GuiButton(GuiItem.of(Material.PLAYER_HEAD, text("moderation.gui.home.online"), wrapped("moderation.gui.home.online-lore")),
                            PlayerTools.VIEW_PROFILE, click -> click.open(online)), viewer));
            view.place(GuiRows.slot(PUNISH_ROW, 2), new GuiButton(GuiItem.of(Material.COMPASS, text("gui.find-player.button"),
                    wrapped("gui.find-player.button-hint")), PlayerTools.VIEW_PROFILE,
                    click -> findPlayer.ask(click.viewer(), () -> this.open(click.viewer()))), viewer);
        }
        GuiRows.label(view, GuiRows.slot(PUNISH_ROW, 0), GuiGlass.RED, text("moderation.gui.moderate.row.punish"));

        list(view, viewer, 1, Material.REDSTONE_TORCH, "active", IN_FORCE);
        list(view, viewer, 2, PunishKind.BAN.material(), "bans", IN_FORCE.of(Kind.BANS));
        list(view, viewer, 3, PunishKind.MUTE.material(), "mutes", IN_FORCE.of(Kind.MUTES));
        list(view, viewer, 4, PunishKind.FREEZE.material(), "frozen", IN_FORCE.of(Kind.FREEZES));
        list(view, viewer, 5, PunishKind.WARN.material(), "warnings", IN_FORCE.of(Kind.WARNINGS));
        list(view, viewer, 6, Material.WRITTEN_BOOK, "recent", PunishmentFilter.NONE);
        GuiRows.label(view, GuiRows.slot(LOOK_ROW, 0), GuiGlass.LIGHT_BLUE, text("moderation.gui.moderate.row.look"));

        UUID id = viewer.getUniqueId();
        boolean staffMode = ctx.staffModeState().isActive(id);
        toggle(view, viewer, 1, Material.ENDER_EYE, "vanish", ctx.vanishService().isVanished(id), ModerationPermissions.VANISH, ModerationActionIds.VANISH);
        toggle(view, viewer, 2, Material.NETHER_STAR, "staffmode", staffMode, ModerationPermissions.STAFFMODE,
                staffMode ? ModerationActionIds.STAFF_MODE_EXIT : ModerationActionIds.STAFF_MODE_ENTER);
        toggle(view, viewer, 3, Material.GOLDEN_APPLE, "godmode", ctx.godmodeState().isEnabled(id), ModerationPermissions.GODMODE, ModerationActionIds.GODMODE);
        toggle(view, viewer, 4, Material.SLIME_BALL, "collision", !ctx.collisionState().isManuallyDisabled(id), ModerationPermissions.COLLISION,
                ModerationActionIds.NO_COLLISION);
        GuiRows.label(view, GuiRows.slot(OWN_ROW, 0), GuiGlass.LIME, text("moderation.gui.home.own"));
    }

    /** A list with how many are in it - the number is there a moment after the name. */
    private void list(GuiView view, Player viewer, int column, Material material, String key, PunishmentFilter filter) {
        int slot = GuiRows.slot(LOOK_ROW, column);
        List<Component> lore = wrapped("moderation.gui.home." + key + "-lore");
        GuiButton button = new GuiButton(GuiItem.of(material, text("moderation.gui.home." + key), lore), ModerationPermissions.VIEW,
                click -> click.open(new PunishmentListPage(ctx, filter)));
        view.place(slot, button, viewer);
        if (!button.isVisibleTo(viewer)) {
            return;
        }
        ctx.punishmentService().count(filter.query(1, 0)).thenAccept(count -> ctx.scheduler().runOnMainThread(() -> {
            if (view.isOpenFor(viewer)) {
                view.place(slot, button.withItem(GuiItem.of(material, text("moderation.gui.home." + key + "-count", count), lore).amount(count)), viewer);
            }
        }));
    }

    private void toggle(GuiView view, Player viewer, int column, Material material, String key, boolean on, PermissionNode permission, ActionId action) {
        view.place(GuiRows.slot(OWN_ROW, column), new GuiButton(GuiSwitch.item(messages, material, on, text("moderation.gui.home." + key),
                wrapped("moderation.gui.home." + key + "-lore")), permission,
                click -> ModerationGuiActions.<Void>runAction(ctx, click.viewer(), action, null, () -> this.open(click.viewer()))), viewer);
    }
}
