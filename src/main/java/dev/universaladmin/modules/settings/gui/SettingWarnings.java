package dev.universaladmin.modules.settings.gui;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.Optional;

/**
 * What a click on a setting does that nobody would guess from its name - said
 * in a question before the click counts (ADR 0037). A setting asks because
 * the language files have a text for it, so an extension's setting can, too:
 * {@code settings.entry.<path>.warning} before any change,
 * {@code settings.entry.<path>.warning-off} before it is switched off.
 */
final class SettingWarnings {

    private static final String MODULES = "modules.";

    private SettingWarnings() {
    }

    /** @param newValue what the setting is about to be, {@code null} for "back to the default" */
    static Optional<String> before(MessageService messages, String path, String newValue) {
        String entry = "settings.entry." + path;
        if ("false".equalsIgnoreCase(newValue)) {
            // Switching a whole feature off: its description says what is gone then.
            Optional<String> off = text(messages, entry + (path.startsWith(MODULES) ? ".description" : ".warning-off"));
            if (off.isPresent()) {
                return off;
            }
        }
        return text(messages, entry + ".warning");
    }

    private static Optional<String> text(MessageService messages, String key) {
        return Optional.of(MessageKey.of(key)).filter(messages::has).map(messages::get);
    }
}
