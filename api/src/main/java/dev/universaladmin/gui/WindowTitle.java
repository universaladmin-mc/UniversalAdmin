package dev.universaladmin.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;

/**
 * Makes a title readable on the light grey of a chest. The texts are written
 * for the dark background of a tooltip, where the same title stands in the
 * header: gold on a chest has a contrast of 1.1 to 1 - it is hardly there.
 */
final class WindowTitle {

    /** The grey of the chest the title is written on. */
    static final TextColor BACKGROUND = TextColor.color(0xC6C6C6);
    /** More than the 4.5 to 1 that small text needs. */
    static final double CONTRAST = 5.0;

    private WindowTitle() {
    }

    /** Every colour as dark as it has to be, but still that colour: gold becomes a dark gold, a red question stays red. */
    static Component readable(Component title) {
        TextColor color = title.color();
        Component own = color == null ? title : title.color(dark(color));
        return own.children(title.children().stream().map(WindowTitle::readable).toList());
    }

    private static TextColor dark(TextColor color) {
        TextColor dark = color;
        for (int percent = 95; contrast(dark) < CONTRAST; percent -= 5) {
            dark = TextColor.color(color.red() * percent / 100, color.green() * percent / 100, color.blue() * percent / 100);
        }
        return dark;
    }

    /** How well {@code color} can be told from the background, the way the WCAG measures it: 1 (not at all) to 21. */
    static double contrast(TextColor color) {
        double background = luminance(BACKGROUND);
        double text = luminance(color);
        return (Math.max(background, text) + 0.05) / (Math.min(background, text) + 0.05);
    }

    private static double luminance(TextColor color) {
        return 0.2126 * linear(color.red()) + 0.7152 * linear(color.green()) + 0.0722 * linear(color.blue());
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}
