package dev.universaladmin.modules.moderation;

import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.network.NetworkService;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The real name stored with a punishment, so the history reads "Steve", not a
 * UUID: online here, last seen in the shared player profiles, or - without
 * one - online elsewhere in the network or known to this server. The server
 * itself comes last, as it may know a player by a nick. Call on the main
 * thread.
 */
public final class TargetNames {

    private final NetworkService network;
    private final ServiceRegistry services;

    public TargetNames(NetworkService network, ServiceRegistry services) {
        this.network = network;
        this.services = services;
    }

    public CompletableFuture<String> nameOf(UUID playerId) {
        Player online = Bukkit.getPlayer(playerId);
        if (online != null) {
            return CompletableFuture.completedFuture(PlayerNames.real(online));
        }
        String otherwise = withoutProfile(playerId);
        return services.get(PlayerDirectory.class)
                .map(directory -> directory.findById(playerId).handle((found, error) -> {
                    if (error != null || found.isEmpty()) {
                        return otherwise;
                    }
                    PlayerNames.remember(playerId, found.get().name());
                    return found.get().name();
                }))
                .orElseGet(() -> CompletableFuture.completedFuture(otherwise));
    }

    private String withoutProfile(UUID playerId) {
        return network.player(playerId).map(elsewhere -> PlayerNames.real(playerId, elsewhere.name()))
                .orElseGet(() -> {
                    String known = PlayerNames.of(playerId);
                    // Never longer than a Minecraft name (the column holds 16 characters).
                    return known.equals(playerId.toString()) ? known.substring(0, 8) : known;
                });
    }
}
