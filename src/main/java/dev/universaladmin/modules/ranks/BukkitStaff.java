package dev.universaladmin.modules.ranks;

import dev.universaladmin.core.PlayerNames;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

final class BukkitStaff implements ServerStaff {

    static Standing of(Player player) {
        return Standing.of(node -> player.hasPermission(node.value()), player.isOp(), () -> given(player));
    }

    /** What the permission plugin lists for them, in which a {@code *} is a {@code *}. */
    private static Set<String> given(Player player) {
        return player.getEffectivePermissions().stream().filter(PermissionAttachmentInfo::getValue)
                .map(info -> info.getPermission().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }

    @Override
    public Optional<Standing> online(UUID playerId) {
        return Optional.ofNullable(Bukkit.getPlayer(playerId)).map(BukkitStaff::of);
    }

    @Override
    public Optional<Standing> power(UUID playerId) {
        if (operator(playerId)) {
            return Optional.of(Standing.OPERATOR);
        }
        return Optional.ofNullable(Bukkit.getPlayer(playerId)).filter(player -> player.hasPermission(Standing.WILDCARD_PROBE.value()))
                .map(player -> Standing.ALL_PERMISSIONS);
    }

    @Override
    public boolean operator(UUID playerId) {
        return Bukkit.getOfflinePlayer(playerId).isOp();
    }

    @Override
    public Map<UUID, String> operators() {
        Map<UUID, String> operators = new HashMap<>();
        for (OfflinePlayer operator : Bukkit.getOperators()) {
            operators.put(operator.getUniqueId(), PlayerNames.of(operator.getUniqueId()));
        }
        return operators;
    }
}
