package dev.universaladmin.modules.worlds.action;

import org.bukkit.Location;

/** {@code x}/{@code y}/{@code z}/{@code yaw} {@code null} means "use the acting player's current location". */
public record SetWorldSpawnInput(String worldName, Double x, Double y, Double z, Float yaw) {

    public static SetWorldSpawnInput atActorLocation(String worldName) {
        return new SetWorldSpawnInput(worldName, null, null, null, null);
    }

    public static SetWorldSpawnInput at(String worldName, Location location) {
        return new SetWorldSpawnInput(worldName, location.getX(), location.getY(), location.getZ(), location.getYaw());
    }
}
