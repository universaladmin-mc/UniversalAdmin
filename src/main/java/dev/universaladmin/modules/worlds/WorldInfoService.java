package dev.universaladmin.modules.worlds;

import dev.universaladmin.player.Whereabouts;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.command.CommandSender;

/**
 * Pure reads of live {@link World} state - no persistence, no {@link
 * dev.universaladmin.action.Action} (nothing here is a mutation worth
 * auditing), mirrors {@code ServerDashboardService}. Must be called from the
 * main thread, like any other direct Bukkit read.
 */
public final class WorldInfoService {


    /** @param viewer who reads it - vanished staff they do not see are not in the number of players */
    public WorldSummary summary(World world, CommandSender viewer) {
        return new WorldSummary(
                world.getName(), world.getEnvironment(), Whereabouts.seen(viewer, world.getPlayers()), world.getChunkCount(),
                world.getEntityCount(), world.getDifficulty(), world.getTime(), world.hasStorm(), world.isThundering());
    }

    /** @param includeSeed whether the caller holds {@link WorldsPermissions#VIEW_SEED} - the seed is omitted entirely otherwise. */
    public WorldProfileSnapshot profile(World world, boolean includeSeed, CommandSender viewer) {
        return new WorldProfileSnapshot(
                world.getName(), world.getEnvironment(), includeSeed ? world.getSeed() : null, world.getSpawnLocation(),
                border(world), Whereabouts.seen(viewer, world.getPlayers()), world.getChunkCount(), world.getEntityCount(),
                world.getDifficulty(), world.getTime(), world.hasStorm(), world.isThundering());
    }

    /** {@link WorldBorderSnapshot#warningTime()} is in seconds - see {@link WorldBorderWarnings} for why it is read through a helper. */
    public WorldBorderSnapshot border(World world) {
        WorldBorder border = world.getWorldBorder();
        return new WorldBorderSnapshot(
                border.getCenter(), border.getSize(), border.getDamageAmount(), border.getDamageBuffer(),
                border.getWarningDistance(), WorldBorderWarnings.seconds(border));
    }
}
