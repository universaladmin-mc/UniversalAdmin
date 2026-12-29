package dev.universaladmin.gui;

import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;

/**
 * What every page's frame needs from outside the page (ADR 0027): the
 * accent colour of the module a page belongs to - the header row is drawn
 * in it - and the main menu the "Start" button leads to.
 *
 * @since 1.7
 */
public interface GuiStyle {

    /** The accent of the module {@code page} belongs to. */
    GuiGlass accent(GuiPageId page);

    /** The icon in the middle of the header of {@code page} - its module's icon. */
    default Material icon(GuiPageId page) {
        return Material.BOOK;
    }

    /** The main menu, if there is one. */
    default Optional<GuiPage> home() {
        return Optional.empty();
    }

    /**
     * How a page's title looks on the window itself, whatever colours its
     * text has: dark enough for the light grey of a chest. In the header the
     * title keeps its own colours - a tooltip is dark.
     *
     * @since 2.5
     */
    default Component windowTitle(Component title) {
        return WindowTitle.readable(title);
    }

    /** Grey headers, no main menu - for tests and tools. */
    static GuiStyle plain() {
        return page -> GuiGlass.GRAY;
    }
}
