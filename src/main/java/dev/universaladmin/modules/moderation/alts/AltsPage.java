package dev.universaladmin.modules.moderation.alts;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Possible alts of one player - loaded through the audited view action, banned accounts in red. */
public final class AltsPage extends AbstractListGuiPage<AltMatch> {

    private static final GuiPageId ID = GuiPageId.core("moderation.alts");

    private final AltSupport.Context ctx;
    private final PlayerRef target;

    public AltsPage(AltSupport.Context ctx, PlayerRef target) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.target = target;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.ALTS);
    }

    @Override
    protected Component title(Player viewer) {
        return text("moderation.alts.gui.title", target.name());
    }

    @Override
    protected CompletableFuture<List<AltMatch>> loadItems(Player viewer) {
        Actor actor = Actor.player(viewer.getUniqueId(), PlayerNames.real(viewer), new PermissiblePermissionEvaluator(viewer));
        return ctx.actions().<AltActions.Target, List<AltMatch>>execute(AltActions.VIEW, new ActionContext(actor, Source.GUI),
                        new AltActions.Target(target.id(), target.name()))
                .thenApply(result -> result instanceof ActionResult.Success<List<AltMatch>> success ? success.value() : List.of());
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("moderation.alts.gui.empty"), text("moderation.alts.gui.empty-hint", target.name()));
    }

    /** What sharing an address does not mean. */
    @Override
    protected void renderControls(GuiRenderContext context) {
        context.view().place(GuiLayout.TOOL_LEFT_1, GuiItem.of(Material.OAK_SIGN, text("moderation.alts.gui.note"), wrapped("moderation.alts.gui.note-lore")));
    }

    @Override
    protected GuiItem render(AltMatch alt) {
        List<Component> lore = new ArrayList<>();
        if (alt.banned()) {
            lore.add(text("moderation.alts.gui.banned"));
        }
        lore.add(text("moderation.alts.gui.shared", alt.sharedAddresses()));
        lore.add(text("moderation.alts.gui.last-seen", Dates.dateTime(messages, alt.lastSeen())));
        if (ctx.services().get(PlayerTools.class).isPresent()) {
            lore.add(text("moderation.alts.gui.click"));
        }
        Component name = Component.text(alt.name(), alt.banned() ? NamedTextColor.RED : NamedTextColor.GOLD);
        return alt.banned()
                ? GuiItem.of(Material.MACE, name, lore)
                : GuiItem.playerHead(Bukkit.getOfflinePlayer(alt.playerId()), name, lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, AltMatch alt) {
        ctx.services().get(PlayerTools.class).ifPresent(tools -> tools.openProfile(context, new PlayerRef(alt.playerId(), alt.name())));
    }
}
