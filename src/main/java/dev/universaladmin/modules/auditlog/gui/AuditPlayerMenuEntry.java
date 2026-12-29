package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** "What staff did" on a profile: the audit log with the filter set to this player. */
public final class AuditPlayerMenuEntry implements PlayerMenuEntry {

    private final AuditLogGuiContext ctx;
    private final PermissionNode view;

    public AuditPlayerMenuEntry(AuditLogGuiContext ctx, PermissionNode view) {
        this.ctx = ctx;
        this.view = view;
    }

    @Override
    public String id() {
        return "core:audit.about";
    }

    @Override
    public PlayerMenuGroup group() {
        return PlayerMenuGroup.VIEW;
    }

    @Override
    public int order() {
        return 37;
    }

    @Override
    public PermissionNode permission() {
        return view;
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        return GuiItem.of(Material.KNOWLEDGE_BOOK, text("audit.gui.profile-button"), List.of(text("audit.gui.profile-button-hint", target.name())));
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        AuditLogFilter.NONE.about(target).use(context.session());
        context.open(new AuditLogListPage(ctx));
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
    }
}
