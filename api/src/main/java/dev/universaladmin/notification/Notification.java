package dev.universaladmin.notification;

import dev.universaladmin.localization.LocaleScope;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

/**
 * A message for players - staff, or one player.
 *
 * @param localized builds the message again for every recipient, in their language; {@code null} for a fixed
 *                  {@code message} (see {@link #localized(Supplier)}, since 1.9)
 * @param personal  builds the message for one recipient, in their language; {@code null} if everybody is told
 *                  the same (see {@link #personal(Function)}, since 2.6)
 */
public record Notification(
        String title, String message, NotificationSeverity severity, Supplier<String> localized, Function<CommandSender, String> personal) {

    /** The shape before API 2.6 - the same for everyone, in their language. */
    public Notification(String title, String message, NotificationSeverity severity, Supplier<String> localized) {
        this(title, message, severity, localized, null);
    }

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

    /**
     * {@link #localized(Supplier)} for a message that does not tell everybody
     * the same, such as the name of a player who may have a nick
     * ({@link dev.universaladmin.core.PlayerNames#shownTo}). The plain
     * {@link #message()} is what the console may read.
     *
     * @since 2.6
     */
    public static Notification personal(Function<CommandSender, String> message) {
        Supplier<String> forConsole = () -> message.apply(Bukkit.getConsoleSender());
        return new Notification(null, LocaleScope.call(null, forConsole), NotificationSeverity.INFO, forConsole, message);
    }
}
