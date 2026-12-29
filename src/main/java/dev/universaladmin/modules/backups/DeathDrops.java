package dev.universaladmin.modules.backups;

/** What happened to a player's items when they died - whether a restore gives something twice. */
public enum DeathDrops {
    /** They fell to the ground. */
    DROPPED,
    /** The player kept them (the keepInventory game rule, or a plugin). */
    KEPT,
    /** Nothing fell although the player carried something - another plugin took the items, e.g. into a grave. */
    TAKEN
}
