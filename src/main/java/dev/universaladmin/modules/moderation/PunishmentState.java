package dev.universaladmin.modules.moderation;

import java.time.Instant;

/** What became of a punishment - "inactive" alone does not say whether somebody lifted it or its time was up. */
public enum PunishmentState {
    IN_FORCE,
    /** Somebody took it back before its time was up. */
    LIFTED,
    EXPIRED,
    /** Nothing that lasts: a kick. */
    MOMENTARY,
    /** Not in force any more and nobody wrote down why - imported from another plugin. */
    OVER;

    public static PunishmentState of(Punishment punishment, Instant now) {
        if (punishment.type() == PunishmentType.KICK) {
            return MOMENTARY;
        }
        if (punishment.isActiveAt(now)) {
            return IN_FORCE;
        }
        if (punishment.revokedAt() != null) {
            return LIFTED;
        }
        return punishment.expiresAt() != null && !punishment.expiresAt().isAfter(now) ? EXPIRED : OVER;
    }
}
