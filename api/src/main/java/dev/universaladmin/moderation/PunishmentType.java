package dev.universaladmin.moderation;

/**
 * Every kind of punishment. {@code TEMP_BAN} and {@code TEMP_MUTE} end on
 * their own, {@code BAN}, {@code MUTE}, {@code IP_BAN} (which can also have
 * an end), {@code WARN} and {@code FREEZE} last until someone lifts them, and
 * {@code KICK} is over at once: it is only kept for the history. Lifting is
 * not a type of its own - it ends the punishment it is about.
 *
 * <p>A later version may add values, so a {@code switch} in an extension
 * needs a {@code default}. The core has none on purpose: a new value must not
 * compile until every place that tells them apart knows it, e.g. the
 * punishment lists and the enforcement.
 *
 * @since 2.0
 */
public enum PunishmentType {
    KICK,
    BAN,
    TEMP_BAN,
    IP_BAN,
    MUTE,
    TEMP_MUTE,
    WARN,
    FREEZE
}
