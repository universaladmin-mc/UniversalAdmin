package dev.universaladmin.modules.whitelist.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.modules.whitelist.WhitelistMemberView;
import dev.universaladmin.modules.whitelist.WhitelistPermissions;
import dev.universaladmin.modules.whitelist.WhitelistScope;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * Every native whitelist member ({@code Bukkit.getWhitelistedPlayers()} is
 * the source of truth for membership), annotated with UniversalAdmin's own
 * metadata wherever it has any - see {@link WhitelistMemberView}. Paginated
 * via {@link AbstractListGuiPage} since a whitelist can outgrow one page,
 * unlike the small, fixed lists on {@code ServerHomePage}/{@code WorldsHomePage}.
 */
public final class WhitelistMembersListPage extends AbstractListGuiPage<WhitelistMemberView> {

    public static final GuiPageId ID = GuiPageId.core("whitelist.members");

    private final WhitelistGuiContext ctx;
    private final WhitelistScope scope;

    /** @param scope this server's whitelist or the network whitelist (all of whose entries UniversalAdmin manages) */
    public WhitelistMembersListPage(WhitelistGuiContext ctx, WhitelistScope scope) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.scope = scope;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, WhitelistPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text(scope == WhitelistScope.NETWORK ? "whitelist.gui.members.network-title" : "whitelist.gui.members.title");
    }

    @Override
    protected CompletableFuture<List<WhitelistMemberView>> loadItems(Player viewer) {
        return ctx.service(scope).listMembers();
    }

    @Override
    protected GuiItem render(WhitelistMemberView member) {
        throw new UnsupportedOperationException("Not everybody may know who is online");
    }

    @Override
    protected GuiItem render(WhitelistMemberView member, Player viewer) {
        List<Component> lore = new ArrayList<>();
        member.managedEntry().ifPresentOrElse(entry -> {
            lore.add(text("whitelist.gui.members.managed", entry.addedByName(), Dates.date(messages, entry.addedAt())));
            if (entry.expiresAt() != null) {
                lore.add(text("whitelist.gui.members.until", Dates.dateTime(messages, entry.expiresAt())));
            }
            if (entry.reason() != null) {
                lore.addAll(GuiLore.wrap(Component.text(entry.reason(), NamedTextColor.WHITE)));
            }
        }, () -> lore.addAll(wrapped("whitelist.gui.members.external")));
        lore.add(text("gui.hint.open"));
        Component name = Component.text(member.playerName(), NamedTextColor.GOLD);
        if (WhitelistGuiActions.online(viewer, member)) {
            return GuiItem.playerHead(viewer, new PlayerRef(member.playerId(), member.playerName()), name, lore);
        }
        return GuiItem.of(Material.SKELETON_SKULL, name, lore);
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("whitelist.gui.members.empty"), text("whitelist.gui.members.empty-hint"));
    }

    @Override
    protected void onSelect(GuiClickContext context, WhitelistMemberView member) {
        context.open(new WhitelistMemberDetailPage(ctx, member, scope));
    }
}
