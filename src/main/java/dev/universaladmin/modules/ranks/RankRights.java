package dev.universaladmin.modules.ranks;

import dev.universaladmin.permission.PermissionNode;
import java.util.List;
import java.util.stream.Stream;

/**
 * What comes with each {@link StaffRank}. Written out, without wildcards, and
 * closed since 2.3: servers install updates on their own, and an update must
 * not give anybody a right their owner has not given them. A permission added
 * later is therefore never added here - {@code RankRightsTest} keeps both.
 *
 * <p>Helper and moderator are the templates the docs had before. What stops
 * the server, changes its configuration or its plugins, or reaches the whole
 * network is left to the owner.
 */
final class RankRights {

    static final List<PermissionNode> HELPER = nodes(
            "menu.open",
            "reports.view", "reports.manage",
            "chat.staff", "chat.protection.notify", "chat.protection.violations",
            "moderation.use", "moderation.view", "moderation.notify", "moderation.notes",
            "moderation.kick", "moderation.warn", "moderation.mute", "moderation.tempmute", "moderation.unmute",
            "moderation.freeze", "moderation.unfreeze",
            "moderation.vanish", "bypass.vanish",
            "players.view", "players.teleport",
            "network.view", "network.goto");

    static final List<PermissionNode> MODERATOR = and(HELPER,
            "moderation.ban", "moderation.tempban", "moderation.ipban", "moderation.unban",
            "moderation.removewarn", "moderation.punish", "moderation.alts",
            "moderation.staffmode", "moderation.staffmode.recover", "moderation.godmode", "moderation.collision",
            "reports.bypass-limits",
            "chat.manage", "chat.bypass", "chat.protection.view",
            "nick.see",
            "players.inventory.view", "players.enderchest.view",
            "backups.view", "backups.create", "backups.teleport",
            "audit.view",
            "whitelist.view", "whitelist.add",
            "network.send");

    static final List<PermissionNode> ADMIN = and(MODERATOR,
            "status", "update.notify", "ranks.view", "ranks.forget",
            "moderation.alts.forget", "bypass.alt-check",
            "chat.protection.manage",
            "nick.use", "nick.others",
            "players.ip", "players.heal", "players.feed", "players.extinguish",
            "players.effects.add", "players.effects.remove", "players.effects.clear",
            "players.set.health", "players.set.food", "players.set.xp", "players.set.level",
            "players.fly.toggle", "players.fly.speed", "players.walk-speed",
            "players.glow", "players.gravity", "players.collision", "players.gamemode",
            "players.inventory.edit", "players.enderchest.edit",
            "backups.restore", "backups.take",
            "server.view", "server.broadcast", "server.maintenance", "bypass.maintenance", "server.restart",
            "worlds.view", "worlds.view.seed", "worlds.teleport", "worlds.spawn.set", "worlds.time.set", "worlds.weather.set",
            "worlds.difficulty.set", "worlds.border.manage", "worlds.gamerule.manage",
            "whitelist.remove", "whitelist.toggle", "whitelist.temporary", "bypass.network-whitelist",
            "performance.view", "performance.entity-clear",
            "audit.details",
            "network.alert");

    static final List<PermissionNode> OWNER = and(ADMIN,
            "settings.manage", "reload", "update.apply",
            "server.shutdown", "server.maintenance.network", "whitelist.network",
            "moderation.import");

    private RankRights() {
    }

    private static List<PermissionNode> nodes(String... names) {
        return Stream.of(names).map(PermissionNode::core).toList();
    }

    private static List<PermissionNode> and(List<PermissionNode> lower, String... names) {
        return Stream.concat(lower.stream(), nodes(names).stream()).toList();
    }
}
