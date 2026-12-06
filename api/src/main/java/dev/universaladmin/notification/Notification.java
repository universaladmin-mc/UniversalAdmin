package dev.universaladmin.notification;

import dev.universaladmin.localization.LocaleScope;
import java.util.function.Supplier;

/**
 * A message for players - staff, or one player.
 *
 * @param localized builds the message again for every recipient, in their language; {@code null} for a fixed
 *                  {@code message} (see {@link #localized(Supplier)}, since 1.9)
 */
public record Notification(String title, String message, NotificationSeverity severity, Supplier<String> localized) {

    /** The shape before API 1.9 - the same text for everyone. */
    public Notification(String title, String message, NotificationSeverity severity) {
        this(title, message, severity, null);
    }

    public static Notification info(String message) {
        return new Notification(null, message, NotificationSeverity.INFO);
    }

    /**
     * A message built for each recipient in their own language: {@code message}
     * runs once per recipient, in their {@link dev.universaladmin.localization.LocaleScope},
     * so the {@code MessageService} texts in it come out in their language. Its
     * result for the server's language is the plain {@link #message()}.
     *
     * @since 1.9
     */
    public static Notification localized(Supplier<String> message) {
        return new Notification(null, LocaleScope.call(null, message), NotificationSeverity.INFO, message);
    }
}
