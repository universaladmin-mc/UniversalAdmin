package dev.universaladmin.modules.moderation.action;

import java.util.UUID;

/** @param number the only freeze to lift, {@code 0} for every one of the player */
public record UnfreezeInput(UUID targetId, long number) {

    /** Every freeze of the player. */
    public UnfreezeInput(UUID targetId) {
        this(targetId, 0);
    }
}
