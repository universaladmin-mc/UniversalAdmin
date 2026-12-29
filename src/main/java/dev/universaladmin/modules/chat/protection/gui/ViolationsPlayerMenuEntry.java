package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.chat.protection.ProtectionPermissions;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The "Chat violations" button on a player's profile. */
public final class ViolationsPlayerMenuEntry implements PlayerMenuEntry {

    private final ProtectionGuiContext ctx;

    public ViolationsPlayerMenuEntry(ProtectionGuiContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public String id() {
        return "core:chat.violations";
    }

    @Override
    public PlayerMenuGroup group() {
        return PlayerMenuGroup.VIEW;
    }

    @Override
    public int order() {
        return 35;
    }

    @Override
    public PermissionNode permission() {
        return ProtectionPermissions.VIOLATIONS;
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        return GuiItem.of(Material.NAME_TAG, text("chat.protection.gui.profile-button"), List.of(text("chat.protection.gui.profile-button-lore")));
    }

    private Component text(String key) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key)));
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        context.open(new ViolationListPage(ctx, target));
    }
}
