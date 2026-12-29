package dev.universaladmin.gui;

import dev.universaladmin.module.GuiIcon;
import org.bukkit.Material;

/**
 * The one place a {@link Material} gets chosen from a module- or
 * framework-level icon concept - see the "Icons" section of
 * docs/development/gui-framework.md. No {@code GuiPage} implementation
 * should reference {@link Material} directly for a module icon or a
 * standard framework control; it asks an {@code IconProvider} instead, so
 * a future resource-pack-aware provider (custom model data, not just a
 * vanilla {@code Material}) can replace {@code MaterialIconProvider}
 * without touching a single page.
 *
 * <p>The default methods are the small, fixed set of icons the framework
 * itself needs for chrome that every page shares (back/close/refresh,
 * pagination, loading/empty/error placeholders) - a module never defines
 * its own version of these.
 */
public interface IconProvider {

    /** Resolves a module- or feature-declared {@link GuiIcon} to a concrete {@link Material}. */
    Material resolve(GuiIcon icon);

    default Material back() {
        return Material.ARROW;
    }

    /** The "Start" button of every page's header - back to the main menu. @since 1.7 */
    default Material home() {
        return Material.NETHER_STAR;
    }

    default Material close() {
        return Material.BARRIER;
    }

    default Material refresh() {
        return Material.CLOCK;
    }

    default Material previousPage() {
        return Material.ARROW;
    }

    default Material nextPage() {
        return Material.ARROW;
    }

    default Material pageIndicator() {
        return Material.PAPER;
    }

    default Material loading() {
        return Material.YELLOW_STAINED_GLASS_PANE;
    }

    /** "Nothing here" - white, so it does not look like the grey panes that only fill space. */
    default Material empty() {
        return Material.WHITE_STAINED_GLASS_PANE;
    }

    default Material error() {
        return Material.RED_STAINED_GLASS_PANE;
    }

    default Material confirm(ConfirmationDialog.DangerLevel dangerLevel) {
        return switch (dangerLevel) {
            case NORMAL -> Material.LIME_WOOL;
            case WARNING -> Material.YELLOW_WOOL;
            case DANGEROUS -> Material.RED_WOOL;
        };
    }

    /** Grey wool since 2.5: a barrier is "close", and red is the dangerous choice, not the harmless one. */
    default Material cancel() {
        return Material.GRAY_WOOL;
    }
}
