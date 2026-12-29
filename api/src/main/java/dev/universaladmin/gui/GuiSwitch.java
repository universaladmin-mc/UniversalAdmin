package dev.universaladmin.gui;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.Material;

/**
 * Something that is on or off, shown the same way in every menu: lime or
 * glinting while it is on, grey or plain while it is off - and said in the
 * name, too, so that nobody has to tell colours apart or read a tooltip
 * ("Vanish: on"). Red never means "off", it means "bad".
 *
 * @since 2.5
 */
public final class GuiSwitch {

    private GuiSwitch() {
    }

    /** {@code label: on} as a lime dye, {@code label: off} as a grey one. */
    public static GuiItem item(MessageService messages, boolean on, Component label, List<Component> lore) {
        return GuiItem.of(on ? Material.LIME_DYE : Material.GRAY_DYE, name(messages, on, label), lore);
    }

    /** The same with a {@code material} of its own, which glints while it is on - for several switches side by side. */
    public static GuiItem item(MessageService messages, Material material, boolean on, Component label, List<Component> lore) {
        return GuiItem.of(material, name(messages, on, label), lore).glint(on);
    }

    /** {@code label: on} in the language of the menu being drawn. */
    public static Component name(MessageService messages, boolean on, Component label) {
        return Component.join(JoinConfiguration.noSeparators(), label, Component.text(": "), state(messages, on));
    }

    /** "on" in green, "off" in grey. */
    public static Component state(MessageService messages, boolean on) {
        return ComponentMessages.render(messages.get(MessageKey.of(on ? "gui.on" : "gui.off")));
    }
}
