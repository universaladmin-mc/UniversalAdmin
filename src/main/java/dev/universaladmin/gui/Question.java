package dev.universaladmin.gui;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import org.bukkit.entity.Player;

/**
 * Asks before a click with a big or a silent effect (ADR 0037) - unless the
 * server owner switched questions off ({@code gui.confirmations}).
 */
public final class Question {

    private Question() {
    }

    /** Runs {@code yes} on the main thread once {@code viewer} agreed, or right away where nobody wants to be asked. */
    public static void ask(Player viewer, GuiFramework framework, MessageService messages, SettingsService settings,
            ConfirmationDialog.Builder question, Runnable yes) {
        if (!settings.get(CoreSettings.GUI_CONFIRMATIONS)) {
            yes.run();
            return;
        }
        question.open(viewer, framework, messages, context -> yes.run());
    }
}
