package dev.universaladmin.modules.moderation;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingsService;
import java.util.Arrays;
import java.util.List;

/**
 * The reasons offered for a punishment: the list in {@code config.yml} if the
 * server has its own, otherwise the one of the language file - players read
 * the reason, and a German server should not have to write its list first.
 */
public final class ReasonPresets {

    /** What {@code config.yml} came with before 2.5. Whoever still has it never made a list of their own. */
    static final List<String> FORMER_DEFAULT =
            List.of("Cheating", "Griefing", "Spam", "Advertising", "Harassment", "Bug Abuse", "Other");

    private ReasonPresets() {
    }

    public static List<String> offered(SettingsService settings, MessageService messages) {
        List<String> own = settings.get(ModerationSettings.REASON_PRESETS).stream()
                .map(String::trim).filter(reason -> !reason.isEmpty()).toList();
        if (!own.isEmpty() && !own.equals(FORMER_DEFAULT)) {
            return own;
        }
        return Arrays.stream(messages.get(MessageKey.of("moderation.reasons")).split(","))
                .map(String::trim).filter(reason -> !reason.isEmpty()).toList();
    }
}
