package dev.universaladmin.modules.moderation.action;

import java.util.UUID;

/** @param number the only mute to lift, {@code 0} for every one of the player */
public record UnmuteInput(UUID targetId, long number) {

    /** Every mute of the player. */
    public UnmuteInput(UUID targetId) {
        this(targetId, 0);
    }
}
