package dev.universaladmin.modules.backups;

import java.time.Instant;

/**
 * One item of a backup that was given to the player on its own.
 *
 * @param times how often; {@code by} and {@code at} describe the last time
 */
public record Handout(boolean enderChest, int slot, int times, String by, Instant at) {
}
