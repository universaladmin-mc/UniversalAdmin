package dev.universaladmin.gui;

import java.util.function.UnaryOperator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

/**
 * Makes a title readable where it stands. The texts are written for the dark
 * background of a tooltip, where the same title stands in the header. On the
 * light grey of a chest gold has a contrast of 1.1 to 1 - it is hardly there -,
 * and a form has no background at all: its title is on the landscape, mostly
 * the sky.
 */
final class WindowTitle {

    /** The grey of the chest the title is written on. */
    static final TextColor BACKGROUND = TextColor.color(0xC6C6C6);
    /** More than the 4.5 to 1 that small text needs. */
    static final double CONTRAST = 5.0;

    /** The sky by day, blurred as it is behind a form. Everything else there is darker. */
    static final TextColor SKY = TextColor.color(0x8CA6D0);
    /** White, the brightest there is, has 2.5 to 1; the dark shadow the game draws below the title does the rest. */
    static final double CONTRAST_ON_SKY = 2.0;

    private WindowTitle() {
    }

    /** Every colour as dark as it has to be, but still that colour: gold becomes a dark gold, a red question stays red. */
    static Component readable(Component title) {
        return recolour(title, WindowTitle::dark);
    }

    /** The same for the title of a form: every colour as light as it has to be, dark green becomes a light green. */
    static Component onLandscape(Component title) {
        return recolour(title, WindowTitle::light);
    }

    private static Component recolour(Component title, UnaryOperator<TextColor> change) {
        TextColor color = title.color();
        Component own = color == null ? title : title.color(change.apply(color));
        return own.children(title.children().stream().map(part -> recolour(part, change)).toList());
    }

    private static TextColor dark(TextColor color) {
        TextColor dark = color;
        for (int percent = 95; contrast(dark, BACKGROUND) < CONTRAST; percent -= 5) {
            dark = TextColor.color(color.red() * percent / 100, color.green() * percent / 100, color.blue() * percent / 100);
        }
        return dark;
    }

    /** Lighter than the sky, not darker: the same title may stand on a dark forest. */
    private static TextColor light(TextColor color) {
        TextColor light = color;
        for (int percent = 5; luminance(light) < luminance(SKY) || contrast(light, SKY) < CONTRAST_ON_SKY; percent += 5) {
            light = TextColor.lerp(percent / 100f, color, NamedTextColor.WHITE);
        }
        return light;
    }

    /** How well two colours can be told from each other, the way the WCAG measures it: 1 (not at all) to 21. */
    static double contrast(TextColor text, TextColor background) {
        double one = luminance(text);
        double other = luminance(background);
        return (Math.max(one, other) + 0.05) / (Math.min(one, other) + 0.05);
    }

    private static double luminance(TextColor color) {
        return 0.2126 * linear(color.red()) + 0.7152 * linear(color.green()) + 0.0722 * linear(color.blue());
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}
