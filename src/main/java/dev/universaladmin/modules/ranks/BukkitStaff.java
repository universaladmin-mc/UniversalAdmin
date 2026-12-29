package dev.universaladmin.modules.ranks;

import dev.universaladmin.core.PlayerNames;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

final class BukkitStaff implements ServerStaff {

    static Standing of(Player player) {
        return Standing.of(node -> player.hasPermission(node.value()), player.isOp());
    }

    @Override
    public Optional<Standing> online(UUID playerId) {
        return Optional.ofNullable(Bukkit.getPlayer(playerId)).map(BukkitStaff::of);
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
