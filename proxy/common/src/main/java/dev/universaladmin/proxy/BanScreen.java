package dev.universaladmin.proxy;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/**
 * The disconnect screen for a banned player. The texts come from the
 * config (MiniMessage); {@code <reason>}, {@code <expires>},
 * {@code <remaining>} and {@code <number>} are inserted as plain text, so a
 * reason can never smuggle formatting or click events into the screen. The
 * number and the owner's own line come behind the text, as on the servers.
 */
public final class BanScreen {

    private static final String DEFAULT_PATTERN = "yyyy-MM-dd HH:mm";

    private final String permanent;
    private final String temporary;
    private final String noReason;
    private final String number;
    private final String extraLine;
    private final DateTimeFormatter dates;

    /**
     * @param number    text with the number of the ban, empty for none
     * @param extraLine the owner's own line, empty for none
     */
    public BanScreen(String permanent, String temporary, String noReason, String number, String extraLine, String datePattern, ProxyLog log) {
        this.permanent = permanent;
        this.temporary = temporary;
        this.noReason = noReason;
        this.number = number;
        // In quotes of the other kind (') a line break in the config is a backslash and an n.
        this.extraLine = extraLine.replace("\\n", "\n");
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
        TagResolver banNumber = Placeholder.unparsed("number", Long.toString(ban.number()));
        Component text = ban.expiresAt() == null
                ? ProxyText.render(permanent, Placeholder.unparsed("reason", reason), banNumber)
                : ProxyText.render(temporary,
                        Placeholder.unparsed("reason", reason),
                        Placeholder.unparsed("expires", dates.format(ban.expiresAt())),
                        Placeholder.unparsed("remaining", remaining(Duration.between(now, ban.expiresAt()))), banNumber);
        // Each on its own, so that a colour left open in one text does not run into the next.
        return Component.textOfChildren(text, ProxyText.render(number, banNumber),
                extraLine.isBlank() ? Component.empty() : ProxyText.render("\n" + extraLine));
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
