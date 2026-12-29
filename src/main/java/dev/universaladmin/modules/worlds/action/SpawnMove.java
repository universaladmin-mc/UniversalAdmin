package dev.universaladmin.modules.worlds.action;

import org.bukkit.Location;

/** A world's spawn before and after it was set - {@code before} puts it back. */
public record SpawnMove(Location before, Location after) {
}
