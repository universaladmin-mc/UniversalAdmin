package dev.universaladmin.gui;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

/**
 * An icon is a picture: without this the game writes below our text what the
 * item is good for ("6 Attack Damage" on a sword, "Original" on a written
 * book, "Dynamic" on a player's head). Nothing helps with smithing templates
 * and the disc fragment - do not use them as icons.
 */
final class IconTooltip {

    private IconTooltip() {
    }

    /** Hides every line of the game on {@code icon}, and returns it. Name and lore stay. */
    static ItemStack clean(ItemStack icon) {
        // All of them, so that one a later version adds is used without a change here.
        icon.editMeta(meta -> meta.addItemFlags(ItemFlag.values()));
        TooltipDisplay flags = icon.getData(DataComponentTypes.TOOLTIP_DISPLAY);
        TooltipDisplay.Builder display = TooltipDisplay.tooltipDisplay();
        if (flags != null) {
            display.hiddenComponents(flags.hiddenComponents());
        }
        // These write a line and have no flag - the song of a music disc on 1.21.7 only.
        icon.setData(DataComponentTypes.TOOLTIP_DISPLAY, display.addHiddenComponents(
                DataComponentTypes.PROFILE, DataComponentTypes.OMINOUS_BOTTLE_AMPLIFIER, DataComponentTypes.JUKEBOX_PLAYABLE));
        return icon;
    }
}
