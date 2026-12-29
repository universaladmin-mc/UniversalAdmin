package dev.universaladmin.modules.moderation.action;

import java.util.UUID;

/** @param number the only ban to lift, {@code 0} for every one of the player */
public record UnbanInput(UUID targetId, long number) {

    /** Every ban of the player. */
    public UnbanInput(UUID targetId) {
        this(targetId, 0);
    }
}
