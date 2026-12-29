package dev.universaladmin.modules.moderation;

import org.bukkit.entity.Player;

/**
 * What staff mode does to the player object itself - reading what they
 * carry, handing out the tools, giving everything back - apart from the
 * decisions in {@link StaffModeService}. Every method runs on the main
 * thread.
 */
interface StaffModeLoadout {

    /** Everything staff mode replaces, as the player has it right now. */
    StaffModeSnapshot capture(Player player);

    /** Whether the player still has exactly what {@code snapshot} holds. */
    boolean unchanged(Player player, StaffModeSnapshot snapshot);

    /** Empties the inventory, hands out the tools and {@link #allowFlight grants flight}. */
    void equip(Player player);

    /** Flight while in staff mode, if {@code moderation.staffmode.auto-fly} is on. */
    void allowFlight(Player player);

    /**
     * Gives everything in {@code snapshot} back and marks it as given back in
     * the player's own data - saved together with the inventory, so the two
     * can never disagree after a crash.
     */
    void giveBack(Player player, StaffModeSnapshot snapshot);

    /** Marks {@code snapshot} as given back without touching anything - its contents are still with the player. */
    void markGivenBack(Player player, StaffModeSnapshot snapshot);

    /** Whether {@code snapshot} was given back already and only its row is still there. */
    boolean givenBack(Player player, StaffModeSnapshot snapshot);
}
