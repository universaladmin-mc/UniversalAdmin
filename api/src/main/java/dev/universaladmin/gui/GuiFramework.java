package dev.universaladmin.gui;

/**
 * The small bundle of framework-internal machinery every {@link AbstractGuiPage}
 * needs, threaded through its constructor like any other explicit dependency
 * (see docs/architecture/gui.md) - not a substitute for the
 * {@code UniversalAdmin platform} anti-pattern that ADR-0004 already rejects,
 * just the GUI-framework-scoped equivalent of {@link dev.universaladmin.action.ActionContext}
 * or {@link dev.universaladmin.module.ModuleContext}. A page still declares
 * its own domain services (a {@code PlayerService}, ...) as separate
 * constructor parameters.
 *
 * <p>One instance is built once in {@code UniversalAdminPlugin#bootstrapCore}
 * and lives on {@link dev.universaladmin.core.UniversalAdmin#guiFramework()}.
 *
 * @param style      the frame's colours and the main menu ({@code @since 1.7})
 * @param objections which buttons are greyed out, and why ({@code @since 2.3})
 */
public record GuiFramework(GuiSessionManager sessions, IconProvider icons, GuiStyle style, GuiObjections objections) {

    public GuiFramework {
        style = style == null ? GuiStyle.plain() : style;
        objections = objections == null ? GuiObjections.none() : objections;
    }

    /** Before 2.3: no button is greyed out. */
    public GuiFramework(GuiSessionManager sessions, IconProvider icons, GuiStyle style) {
        this(sessions, icons, style, GuiObjections.none());
    }

    /** Before 1.7: grey headers and no "Start" button. */
    public GuiFramework(GuiSessionManager sessions, IconProvider icons) {
        this(sessions, icons, GuiStyle.plain());
    }
}
