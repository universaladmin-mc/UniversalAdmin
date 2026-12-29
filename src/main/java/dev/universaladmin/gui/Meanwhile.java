package dev.universaladmin.gui;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import org.bukkit.entity.Player;

/**
 * For a page that is open for two: a button does what it said when it was
 * drawn, or nothing. If somebody else changed the value since, a click on
 * "off" would otherwise switch it on again (ADR 0037).
 */
public final class Meanwhile {

    private Meanwhile() {
    }

    /**
     * Says that {@code what} is {@code now} by now, and that it stays that way. The page is drawn again after it.
     *
     * @param what a text, or a {@link MessageKey} for one in the viewer's language
     * @param now  the same
     */
    public static void changed(Player viewer, MessageService messages, Object what, Object now) {
        GuiActions.report(viewer, messages, ActionResult.failure(ActionResult.FailureReason.CONFLICT,
                MessageKey.of("gui.changed-meanwhile"), what, now), null);
    }

    /** How a switch is called in {@link #changed}. */
    public static MessageKey state(boolean on) {
        return MessageKey.of(on ? "gui.on" : "gui.off");
    }
}
