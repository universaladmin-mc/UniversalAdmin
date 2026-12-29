package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.Optional;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * What a {@link PunishForm} can do to a player. A ban for a while and one
 * for ever are one button each for whoever punishes, but two permissions and
 * two actions - the form only offers the durations the viewer may give.
 */
enum PunishKind {
    WARN(Material.BOOK, null, null, ModerationPermissions.WARN, ModerationActionIds.WARN),
    MUTE(Material.NOTE_BLOCK, ModerationPermissions.TEMPMUTE, ModerationActionIds.TEMP_MUTE, ModerationPermissions.MUTE, ModerationActionIds.MUTE),
    KICK(Material.LEATHER_BOOTS, null, null, ModerationPermissions.KICK, ModerationActionIds.KICK),
    FREEZE(Material.PACKED_ICE, null, null, ModerationPermissions.FREEZE, ModerationActionIds.FREEZE),
    /** The ban hammer. Not a barrier: that is "close" on every page. */
    BAN(Material.MACE, ModerationPermissions.TEMPBAN, ModerationActionIds.TEMP_BAN, ModerationPermissions.BAN, ModerationActionIds.BAN),
    IP_BAN(Material.REDSTONE_BLOCK, ModerationPermissions.IPBAN, ModerationActionIds.IP_BAN, ModerationPermissions.IPBAN, ModerationActionIds.IP_BAN);

    private final Material material;
    /** For a while - {@code null} for what has no duration. */
    private final PermissionNode temporaryPermission;
    private final ActionId temporaryAction;
    /** For ever, or what has no duration. */
    private final PermissionNode permission;
    private final ActionId action;

    PunishKind(Material material, PermissionNode temporaryPermission, ActionId temporaryAction, PermissionNode permission, ActionId action) {
        this.material = material;
        this.temporaryPermission = temporaryPermission;
        this.temporaryAction = temporaryAction;
        this.permission = permission;
        this.action = action;
    }

    Material material() {
        return material;
    }

    /** For ever, or what has no duration. */
    PermissionNode permission() {
        return permission;
    }

    /** The end of the language keys: {@code moderation.gui.moderate.<key>}, {@code moderation.gui.form.<key>.title}, ... */
    String key() {
        return switch (this) {
            case WARN -> "warn";
            case MUTE -> "mute";
            case KICK -> "kick";
            case FREEZE -> "freeze";
            case BAN -> "ban";
            case IP_BAN -> "ipban";
        };
    }

    /** The button that leads to its form, the same on every page: the name, and one line about what it does. */
    GuiItem item(ModerationGuiContext ctx) {
        return GuiItem.of(material, ctx.text("moderation.gui.moderate." + key()), List.of(ctx.text("moderation.gui.moderate." + key() + "-lore")));
    }

    boolean hasDuration() {
        return temporaryAction != null;
    }

    boolean mayForAWhile(Player viewer) {
        return hasDuration() && viewer.hasPermission(temporaryPermission.value());
    }

    boolean mayForEver(Player viewer) {
        return hasDuration() && viewer.hasPermission(permission.value());
    }

    /** What lets {@code viewer} do this at all, empty if nothing does. */
    Optional<PermissionNode> allowedBy(Player viewer) {
        if (mayForAWhile(viewer)) {
            return Optional.of(temporaryPermission);
        }
        return viewer.hasPermission(permission.value()) ? Optional.of(permission) : Optional.empty();
    }

    /** The action a click leads to for {@code viewer} - the one the guards are asked about before anything is filled in. */
    ActionId actionFor(Player viewer) {
        return mayForAWhile(viewer) ? temporaryAction : action;
    }

    ActionId action(boolean permanent) {
        return hasDuration() && !permanent ? temporaryAction : action;
    }

    /** Asks once more after the form: it shuts somebody out, and the answer to a form is easily sent. */
    boolean asksAgain() {
        return this == BAN || this == IP_BAN;
    }
}
