package dev.universaladmin.modules.players.action;

import java.util.UUID;

/**
 * Input for {@code TeleportPlayerAction}. Which fields matter depends on
 * {@code kind}: {@code referenceId} only for {@link TeleportKind#PLAYER_TO_PLAYER},
 * {@code x/y/z} (and optional {@code worldName}, else the target's current
 * world) only for {@link TeleportKind#COORDINATES}. Unused fields are
 * {@code null}/{@code 0}.
 */
public record TeleportInput(
        TeleportKind kind, UUID targetId, UUID referenceId, String worldName, double x, double y, double z) {

    /** How far out a player can stand - Minecraft's own limit, just inside the world's edge at 30 million. */
    private static final double MAX_HORIZONTAL = 29_999_984;
    private static final double MAX_VERTICAL = 20_000_000;

    /** Whether {@code x/y/z} are real numbers inside the world - a typed "NaN" or "1e300" is not a place. */
    public boolean validPosition() {
        return Math.abs(x) <= MAX_HORIZONTAL && Math.abs(z) <= MAX_HORIZONTAL && Math.abs(y) <= MAX_VERTICAL;
    }

    public static TeleportInput of(TeleportKind kind, UUID targetId) {
        return new TeleportInput(kind, targetId, null, null, 0, 0, 0);
    }

    public static TeleportInput toPlayer(UUID targetId, UUID referenceId) {
        return new TeleportInput(TeleportKind.PLAYER_TO_PLAYER, targetId, referenceId, null, 0, 0, 0);
    }

    public static TeleportInput toCoordinates(UUID targetId, String worldName, double x, double y, double z) {
        return new TeleportInput(TeleportKind.COORDINATES, targetId, null, worldName, x, y, z);
    }
}
