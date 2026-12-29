package dev.universaladmin.modules.whitelist.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Question;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.whitelist.WhitelistEntry;
import dev.universaladmin.modules.whitelist.WhitelistMemberView;
import dev.universaladmin.modules.whitelist.WhitelistPermissions;
import dev.universaladmin.modules.whitelist.WhitelistScope;
import dev.universaladmin.modules.whitelist.action.WhitelistActionIds;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Ephemeral - built fresh per click with the target member baked in, like {@code WorldProfilePage}. Never registered in {@code GuiRegistry}. */
public final class WhitelistMemberDetailPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("whitelist.member");

    private final WhitelistGuiContext ctx;
    private final WhitelistMemberView member;
    private final WhitelistScope scope;

    public WhitelistMemberDetailPage(WhitelistGuiContext ctx, WhitelistMemberView member, WhitelistScope scope) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.scope = scope;
        this.member = member;
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, WhitelistPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return Component.text(member.playerName());
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();

        List<GuiItem> fields = new ArrayList<>();
        fields.add(head(viewer));
        Optional<WhitelistEntry> managed = member.managedEntry();
        if (managed.isPresent()) {
            WhitelistEntry entry = managed.get();
            fields.add(field(Material.WRITABLE_BOOK, "whitelist.gui.member.added-by", entry.addedByName()));
            fields.add(field(Material.PAPER, "whitelist.gui.member.added-at", Dates.dateTime(messages, entry.addedAt())));
            fields.add(field(Material.CLOCK, "whitelist.gui.member.expires", entry.expiresAt() != null
                    ? Dates.dateTime(messages, entry.expiresAt()) : messages.get(MessageKey.of("whitelist.gui.member.permanent"))));
            if (entry.reason() != null) {
                fields.add(longField(Material.BOOK, "whitelist.gui.member.reason", entry.reason()));
            }
            if (entry.notes() != null) {
                fields.add(longField(Material.BOOK, "whitelist.gui.member.notes", entry.notes()));
            }
        } else {
            fields.add(GuiItem.of(Material.PAPER, text("whitelist.gui.member.source").colorIfAbsent(NamedTextColor.GRAY),
                    wrapped("whitelist.gui.members.external")));
        }
        for (int i = 0; i < fields.size(); i++) {
            view.place(GuiLayout.contentSlot(i), fields.get(i));
        }
        view.place(GuiLayout.contentSlot(GuiLayout.COLUMNS), new GuiButton(GuiItem.of(Material.RED_DYE, text("whitelist.gui.member.remove")),
                WhitelistPermissions.REMOVE, clickCtx -> confirmRemove(clickCtx.viewer()))
                .against(removal(), ActionTarget.player(member.playerId(), member.playerName())), viewer);
    }

    private ActionId removal() {
        return scope == WhitelistScope.NETWORK ? WhitelistActionIds.NETWORK_REMOVE : WhitelistActionIds.REMOVE;
    }

    private void confirmRemove(Player viewer) {
        // Reopens the list rather than this page, which shows somebody who is no longer on it.
        Question.ask(viewer, framework, messages, ctx.settings(),
                ConfirmationDialog.ask(text("whitelist.gui.member.remove-title", member.playerName()))
                        .icon(Material.RED_DYE)
                        .danger(ConfirmationDialog.DangerLevel.WARNING)
                        .line(text("whitelist.gui.member.confirm-remove", member.playerName()))
                        .confirmLabel(text("whitelist.gui.member.remove")),
                () -> WhitelistGuiActions.runAction(ctx, viewer, new PlayerRef(member.playerId(), member.playerName()), removal(), member.playerId(),
                        () -> new WhitelistMembersListPage(ctx, scope).open(viewer)));
    }

    private GuiItem head(Player viewer) {
        Component name = Component.text(member.playerName(), NamedTextColor.GOLD);
        List<Component> lore = List.of(Component.text(member.playerId().toString(), NamedTextColor.DARK_GRAY));
        if (WhitelistGuiActions.online(viewer, member)) {
            return GuiItem.playerHead(viewer, new PlayerRef(member.playerId(), member.playerName()), name, lore);
        }
        return GuiItem.of(Material.SKELETON_SKULL, name, lore);
    }

    /** What it is and its value in the name - readable without hovering. */
    private GuiItem field(Material material, String labelKey, String value) {
        return GuiItem.of(material, text(labelKey).colorIfAbsent(NamedTextColor.GRAY)
                .append(Component.text(": ", NamedTextColor.DARK_GRAY)).append(Component.text(value, NamedTextColor.WHITE)));
    }

    private GuiItem longField(Material material, String labelKey, String value) {
        return GuiItem.of(material, text(labelKey).colorIfAbsent(NamedTextColor.GRAY),
                GuiLore.wrap(Component.text(value, NamedTextColor.WHITE)));
    }
}
