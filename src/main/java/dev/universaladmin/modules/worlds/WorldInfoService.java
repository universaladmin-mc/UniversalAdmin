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

    /** @param viewer who reads it - vanished staff they do not see are in no number, neither of players nor of entities */
    public WorldSummary summary(World world, CommandSender viewer) {
        return new WorldSummary(
                world.getName(), world.getEnvironment(), Whereabouts.seen(viewer, world.getPlayers()), world.getChunkCount(),
                entities(world, viewer), world.getDifficulty(), world.getTime(), world.hasStorm(), world.isThundering());
    }

    /** @param includeSeed whether the caller holds {@link WorldsPermissions#VIEW_SEED} - the seed is omitted entirely otherwise. */
    public WorldProfileSnapshot profile(World world, boolean includeSeed, CommandSender viewer) {
        return new WorldProfileSnapshot(
                world.getName(), world.getEnvironment(), includeSeed ? world.getSeed() : null, world.getSpawnLocation(),
                border(world), Whereabouts.seen(viewer, world.getPlayers()), world.getChunkCount(), entities(world, viewer),
                world.getDifficulty(), world.getTime(), world.hasStorm(), world.isThundering());
    }

    /** Players are entities, too: a number that does not fit the players beside it tells that somebody is there. */
    private static int entities(World world, CommandSender viewer) {
        return world.getEntityCount() - (world.getPlayers().size() - Whereabouts.seen(viewer, world.getPlayers()));
    }

    /** {@link WorldBorderSnapshot#warningTime()} is in seconds - see {@link WorldBorderWarnings} for why it is read through a helper. */
    public WorldBorderSnapshot border(World world) {
        WorldBorder border = world.getWorldBorder();
        return new WorldBorderSnapshot(
                border.getCenter(), border.getSize(), border.getDamageAmount(), border.getDamageBuffer(),
                border.getWarningDistance(), WorldBorderWarnings.seconds(border));
    }
}
