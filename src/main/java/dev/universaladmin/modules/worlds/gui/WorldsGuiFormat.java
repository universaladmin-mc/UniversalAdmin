package dev.universaladmin.modules.worlds.gui;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.worlds.WeatherState;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Difficulty;
import org.bukkit.Material;
import org.bukkit.World;

/** Small formatting helpers shared by every Worlds GUI page - mirrors {@code PlayerGuiFormat}. */
final class WorldsGuiFormat {

    private WorldsGuiFormat() {
    }

    static String weatherLabel(MessageService messages, boolean storm, boolean thundering) {
        WeatherState state = WeatherState.of(storm, thundering);
        return messages.get(MessageKey.of("worlds.gui.weather." + state.name().toLowerCase(Locale.ROOT)));
    }

    /** The block that stands for a world of this environment. */
    static Material material(World.Environment environment) {
        return switch (environment) {
            case NETHER -> Material.NETHERRACK;
            case THE_END -> Material.END_STONE;
            default -> Material.GRASS_BLOCK;
        };
    }

    static Material material(WeatherState weather) {
        return switch (weather) {
            case CLEAR -> Material.SUNFLOWER;
            case RAIN -> Material.WATER_BUCKET;
            case THUNDER -> Material.LIGHTNING_ROD;
        };
    }

    static Material material(Difficulty difficulty) {
        return switch (difficulty) {
            case PEACEFUL -> Material.POPPY;
            case EASY -> Material.WOODEN_SWORD;
            case NORMAL -> Material.IRON_SWORD;
            case HARD -> Material.NETHERITE_SWORD;
        };
    }

    /** {@code Label: value} as an item name - readable without hovering. */
    static Component value(Component label, Component value) {
        return Component.join(JoinConfiguration.noSeparators(), label.colorIfAbsent(NamedTextColor.GRAY),
                Component.text(": ", NamedTextColor.DARK_GRAY), value.colorIfAbsent(NamedTextColor.WHITE));
    }
}
