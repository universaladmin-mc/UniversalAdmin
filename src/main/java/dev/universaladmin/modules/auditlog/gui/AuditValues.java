package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingTexts;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Optional;

/** What an entry says it was before and is now, in words: stored are {@code true}, {@code enabled} and the like. */
final class AuditValues {

    /** The type of the target of a changed setting; its id is the path in config.yml. */
    static final String SETTING = "setting";
    private static final String EXPIRES = "expires ";

    private AuditValues() {
    }

    /** "off → on" - empty unless both are known and differ. */
    static Optional<String> change(MessageService messages, AuditEvent event) {
        if (event.oldValue() == null || event.newValue() == null || Objects.equals(event.oldValue(), event.newValue())) {
            return Optional.empty();
        }
        return Optional.of(value(messages, event, event.oldValue()) + " → " + value(messages, event, event.newValue()));
    }

    static String value(MessageService messages, AuditEvent event, String stored) {
        if (event.target() != null && SETTING.equals(event.target().type())) {
            return SettingTexts.value(messages, event.target().id(), stored);
        }
        if (stored.startsWith(EXPIRES)) {
            try {
                return messages.get(MessageKey.of("audit.value.until"),
                        Dates.dateTime(messages, Instant.parse(stored.substring(EXPIRES.length()))));
            } catch (DateTimeParseException e) {
                return stored;
            }
        }
        return switch (stored) {
            case "true", "enabled" -> messages.get(MessageKey.of("settings.value.on"));
            case "false", "disabled" -> messages.get(MessageKey.of("settings.value.off"));
            case "permanent" -> messages.get(MessageKey.of("audit.value.permanent"));
            case "" -> messages.get(MessageKey.of("settings.value.empty"));
            default -> stored;
        };
    }
}
