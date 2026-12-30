package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.StaffCommandListener;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiItem;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** What an entry looks like in the list: the head of the player it was done to, otherwise something for what it was about. */
final class AuditIcons {

    private AuditIcons() {
    }

    static GuiItem item(Player viewer, AuditEvent event, Component name, List<Component> lore) {
        ActionTarget target = event.target();
        UUID player = target == null ? null : target.playerId();
        return player != null
                ? GuiItem.playerHead(viewer, new PlayerRef(player, target.displayName() == null ? "" : target.displayName()), name, lore)
                : GuiItem.of(material(event), name, lore);
    }

    static Material material(AuditEvent event) {
        String type = event.type().key().name();
        // What stands out in a module of its own.
        if (type.startsWith("server.maintenance")) {
            return Material.IRON_DOOR;
        }
        if (type.startsWith("server.broadcast") || type.equals("network.alert")) {
            return Material.GOAT_HORN;
        }
        if (type.startsWith("chat.protection")) {
            return Material.SHIELD;
        }
        if (type.startsWith("update.")) {
            return Material.EXPERIENCE_BOTTLE;
        }
        return module(event.module());
    }

    /** Also the icon of the area in the filter. */
    static Material module(String module) {
        return switch (module == null ? "" : module) {
            case "players" -> Material.PLAYER_HEAD;
            case "moderation" -> Material.IRON_SWORD;
            case "reports" -> Material.BELL;
            case "chat" -> Material.PAPER;
            case "nick" -> Material.NAME_TAG;
            case "backups" -> Material.RECOVERY_COMPASS;
            case "server" -> Material.REDSTONE_BLOCK;
            case "worlds" -> Material.GRASS_BLOCK;
            case "whitelist" -> Material.FILLED_MAP;
            case "performance" -> Material.CLOCK;
            case "schedule" -> Material.DAYLIGHT_DETECTOR;
            case "network" -> Material.ENDER_EYE;
            case "settings" -> Material.COMPARATOR;
            case StaffCommandListener.MODULE -> Material.COMMAND_BLOCK;
            default -> Material.WRITABLE_BOOK;
        };
    }
}
