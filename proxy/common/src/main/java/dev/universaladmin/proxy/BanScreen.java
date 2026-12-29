package dev.universaladmin.proxy;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

/**
 * The disconnect screen for a banned player. The texts come from the
 * config (MiniMessage); {@code <reason>}, {@code <expires>} and
 * {@code <remaining>} are inserted as plain text, so a reason can never
 * smuggle formatting or click events into the screen.
 */
public final class BanScreen {

    private static final String DEFAULT_PATTERN = "yyyy-MM-dd HH:mm";

    private final String permanent;
    private final String temporary;
    private final String noReason;
    private final DateTimeFormatter dates;

    public BanScreen(String permanent, String temporary, String noReason, String datePattern, ProxyLog log) {
        this.permanent = permanent;
        this.temporary = temporary;
        this.noReason = noReason;
        this.dates = pattern(datePattern, log).withZone(ZoneId.systemDefault());
    }

    private static DateTimeFormatter pattern(String datePattern, ProxyLog log) {
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(datePattern);
            formatter.format(ZonedDateTime.now());
            return formatter;
        } catch (IllegalArgumentException | DateTimeException e) {
            log.warn("messages.date-pattern '" + datePattern + "' in config.yml is not a valid date pattern (" + e.getMessage()
                    + ") - using " + DEFAULT_PATTERN + ".");
            return DateTimeFormatter.ofPattern(DEFAULT_PATTERN);
        }
    }

    public Component render(BanLookup.Ban ban, Instant now) {
        String reason = ban.reason() == null || ban.reason().isBlank() ? noReason : ban.reason();
        if (ban.expiresAt() == null) {
            return ProxyText.render(permanent, Placeholder.unparsed("reason", reason));
        }
        return ProxyText.render(temporary,
                Placeholder.unparsed("reason", reason),
                Placeholder.unparsed("expires", dates.format(ban.expiresAt())),
                Placeholder.unparsed("remaining", remaining(Duration.between(now, ban.expiresAt()))));
    }

    /** "2d 3h", "45m", "30s". */
    static String remaining(Duration duration) {
        long seconds = Math.max(1, duration.getSeconds());
        long days = seconds / 86_400;
        long hours = seconds % 86_400 / 3_600;
        long minutes = seconds % 3_600 / 60;
        if (days > 0) {
            return hours > 0 ? days + "d " + hours + "h" : days + "d";
        }
        if (hours > 0) {
            return minutes > 0 ? hours + "h " + minutes + "m" : hours + "h";
        }
        return minutes > 0 ? minutes + "m" : seconds + "s";
    }
}
