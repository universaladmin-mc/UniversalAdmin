package dev.universaladmin.modules.whitelist.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.Question;
import dev.universaladmin.modules.whitelist.WhitelistPermissions;
import dev.universaladmin.modules.whitelist.WhitelistScope;
import dev.universaladmin.modules.whitelist.action.WhitelistActionIds;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code whitelist.home} - one row for this server's whitelist and, in a
 * network, one for the whitelist of every server: is it on, who is on it, and
 * adding somebody.
 */
public final class WhitelistHomePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("whitelist.home");

    private final WhitelistGuiContext ctx;

    public WhitelistHomePage(WhitelistGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, WhitelistPermissions.VIEW, WhitelistPermissions.TOGGLE, WhitelistPermissions.ADD);
    }

    @Override
    protected Component title(Player viewer) {
        return text("whitelist.gui.home.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        GuiRows.place(context.view(), viewer, 0, 0, GuiGlass.WHITE, text("whitelist.gui.row.server"),
                buttons(viewer, WhitelistScope.SERVER, Bukkit.hasWhitelist(), Bukkit.getWhitelistedPlayers().size()));
        if (ctx.networkWhitelist().available()) {
            GuiRows.place(context.view(), viewer, 1, 0, GuiGlass.CYAN, text("whitelist.gui.row.network"),
                    buttons(viewer, WhitelistScope.NETWORK, ctx.networkWhitelist().enabled(), ctx.networkWhitelist().size()));
        }
    }

    private List<GuiButton> buttons(Player viewer, WhitelistScope scope, boolean on, int listed) {
        boolean network = scope == WhitelistScope.NETWORK;
        List<Component> lore = new ArrayList<>(wrapped(on
                ? (network ? "whitelist.gui.home.network-on-lore" : "whitelist.gui.home.on-lore") : "whitelist.gui.home.off-lore"));
        Component label = text(network ? "whitelist.gui.home.network-switch" : "whitelist.gui.home.switch");
        List<GuiButton> buttons = new ArrayList<>();
        if (may(viewer, scope, WhitelistPermissions.TOGGLE)) {
            lore.add(text(on ? "gui.hint.switch-off" : "gui.hint.switch-on"));
            buttons.add(GuiButton.of(GuiSwitch.item(messages, on, label, lore), clickCtx -> askSwitch(clickCtx.viewer(), scope, !on, listed)));
        } else if (viewer.hasPermission(WhitelistPermissions.VIEW.value())) {
            buttons.add(GuiButton.display(GuiSwitch.item(messages, on, label, lore)));
        }
        buttons.add(new GuiButton(GuiItem.of(Material.BOOK, text("whitelist.gui.home.members", listed),
                List.of(text("whitelist.gui.home.members-lore"), text("gui.hint.open"))),
                WhitelistPermissions.VIEW, clickCtx -> clickCtx.open(new WhitelistMembersListPage(ctx, scope))));
        if (may(viewer, scope, WhitelistPermissions.ADD)) {
            buttons.add(GuiButton.of(GuiItem.of(Material.NAME_TAG, text("whitelist.gui.home.add"), wrapped("whitelist.gui.home.add-lore")),
                    clickCtx -> new WhitelistAddForm(ctx, scope, this).open(clickCtx.viewer())));
        }
        return buttons;
    }

    /** The network whitelist needs its own permission on top of the one for the change. */
    private static boolean may(Player viewer, WhitelistScope scope, PermissionNode change) {
        return viewer.hasPermission(change.value())
                && (scope == WhitelistScope.SERVER || viewer.hasPermission(WhitelistPermissions.NETWORK.value()));
    }

    /** Either way everybody who wants to join feels it at once - and nobody of them sees this menu. */
    private void askSwitch(Player viewer, WhitelistScope scope, boolean on, int listed) {
        boolean network = scope == WhitelistScope.NETWORK;
        ConfirmationDialog.Builder question = ConfirmationDialog
                .ask(text(network ? (on ? "whitelist.gui.switch.network-on" : "whitelist.gui.switch.network-off")
                        : (on ? "whitelist.gui.switch.on" : "whitelist.gui.switch.off")))
                .icon(Material.NAME_TAG)
                .danger(ConfirmationDialog.DangerLevel.WARNING)
                .line(on ? text("whitelist.gui.switch.on-effect", listed) : text("whitelist.gui.switch.off-effect"))
                .confirmLabel(text(on ? "whitelist.gui.switch.confirm-on" : "whitelist.gui.switch.confirm-off"));
        if (on && listed == 0) {
            question.line(text("whitelist.gui.switch.nobody"));
        }
        Question.ask(viewer, framework, messages, ctx.settings(), question, () -> WhitelistGuiActions.<Void>runAction(ctx, viewer,
                network ? (on ? WhitelistActionIds.NETWORK_ENABLE : WhitelistActionIds.NETWORK_DISABLE)
                        : (on ? WhitelistActionIds.ENABLE : WhitelistActionIds.DISABLE),
                null, () -> this.open(viewer)));
    }
}
