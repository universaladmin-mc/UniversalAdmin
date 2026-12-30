package dev.universaladmin.gui;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.ExtensionRights;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;

/**
 * "Staff &amp; rights": how a friend gets to help without getting everything.
 * Rights are given in a permission plugin, not here - the page says whether
 * there is one, what the usual roles may do, and puts the ready command into
 * the chat. Where the staff ranks are running, their list opens from here.
 */
public final class TeamHelpPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("team.help");

    /** The page of the ranks module, if there is one: who has which rank. */
    static final GuiPageId RANKS = GuiPageId.core("ranks.home");
    /** The Settings module's - known here by its name only: this page is for whoever sets the server up. */
    static final PermissionNode PERMISSION = PermissionNode.core("settings.manage");
    /** The one the ranks module asks for before it shows its page. */
    private static final PermissionNode RANKS_PERMISSION = PermissionNode.core("ranks.view");

    /** Planning restarts and announcements, which not every server's ranks bring. */
    private static final PermissionNode PLAN = PermissionNode.core("schedule.manage");

    /** The three roles most servers have, each with the permission that brings everything it needs. */
    enum Role {
        HELPER(Material.LEATHER_HELMET),
        MODERATOR(Material.IRON_HELMET),
        ADMIN(Material.DIAMOND_HELMET);

        private final Material icon;

        Role(Material icon) {
            this.icon = icon;
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        String node() {
            return "uarank." + key();
        }
    }

    private final GuiRegistry pages;

    public TeamHelpPage(GuiFramework framework, MessageService messages, GuiRegistry pages) {
        super(ID, framework, messages);
        this.pages = pages;
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PERMISSION);
    }

    @Override
    protected Component title(Player viewer) {
        return text("team.help.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        Optional<String> plugin = PermissionPlugin.find(name -> Bukkit.getPluginManager().isPluginEnabled(name));

        GuiRows.place(view, viewer, 0, 0, GuiGlass.BLUE, text("team.help.row.plugin"), List.of(plugin
                .map(name -> GuiButton.display(GuiItem.of(Material.LIME_DYE, text("team.help.plugin.found", name), wrapped("team.help.plugin.found-lore"))))
                .orElseGet(() -> GuiButton.of(GuiItem.of(Material.ORANGE_DYE, text("team.help.plugin.missing"),
                        wrapped("team.help.plugin.missing-lore")), click -> tell(click.viewer(), "team.help.plugin.link")))));

        GuiRows.place(view, viewer, 1, 0, GuiGlass.LIME, text("team.help.row.roles"), List.of(
                role(Role.HELPER, plugin), role(Role.MODERATOR, plugin), role(Role.ADMIN, plugin)));

        pages.get(RANKS).ifPresent(ranks -> GuiRows.place(view, viewer, 2, 0, GuiGlass.BROWN, text("team.help.row.look"), List.of(
                new GuiButton(GuiItem.of(Material.GOLDEN_HELMET, text("team.help.ranks"), List.of(text("team.help.ranks-lore"), text("gui.hint.open"))),
                        RANKS_PERMISSION, click -> click.open(ranks)))));
    }

    private GuiButton role(Role role, Optional<String> plugin) {
        List<Component> lore = new ArrayList<>(wrapped("team.help.role." + role.key() + ".may"));
        Permission rank = Bukkit.getPluginManager().getPermission(role.node());
        if (brings(rank, PLAN)) {
            lore.addAll(wrapped("team.help.role.may-plan"));
        }
        for (MessageKey right : ExtensionRights.of(role.key(), node -> brings(rank, node),
                node -> Bukkit.getPluginManager().getPermission(node.value()) != null)) {
            lore.addAll(wrapped("team.help.role.extension", messages.get(right)));
        }
        lore.add(text("team.help.role.click"));
        return GuiButton.of(GuiItem.of(role.icon, text("team.help.role." + role.key() + ".name"), lore), click -> explain(click.viewer(), role, plugin));
    }

    /** The ranks bring what they brought in the version the owner chose (ranks.rights-version), so the permission itself is asked. */
    static boolean brings(Permission rank, PermissionNode right) {
        return rank != null && rank.getChildren().getOrDefault(right.value(), false);
    }

    /** The chat, not the menu, because from there a click puts the command into the input line. */
    private void explain(Player viewer, Role role, Optional<String> plugin) {
        Object name = MessageService.markup(messages.get(MessageKey.of("team.help.role." + role.key() + ".name")));
        if (Bukkit.getPluginManager().getPermission(role.node()) == null) {
            // Without the ranks there is no single permission for a role: the lists are in the documentation.
            tell(viewer, "team.help.role.lists", name);
        } else if (plugin.filter(PermissionPlugin.LUCK_PERMS::equals).isPresent()) {
            tell(viewer, "team.help.role.luckperms", name, role.node());
        } else {
            tell(viewer, "team.help.role.permission", name, role.node());
        }
    }

    private void tell(Player viewer, String key, Object... args) {
        viewer.closeInventory();
        viewer.sendMessage(text(key, args));
    }
}
