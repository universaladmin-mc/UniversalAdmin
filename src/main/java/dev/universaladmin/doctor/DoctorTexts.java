package dev.universaladmin.doctor;

import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.health.HealthResult.Harmless;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * Turns a {@link DoctorLine} into plain text - for the menu and the console
 * with everything in it, for the report file only with what may leave the
 * server. A text or an argument of an extension that cannot be used becomes
 * the line that its check failed, the others stay as they are.
 */
final class DoctorTexts {

    private static final MessageKey NOT_SHOWN = MessageKey.of("doctor.not-shown");
    private static final Logger LOGGER = Logger.getLogger(DoctorTexts.class.getName());
    /** A line, not a novel - what an extension passes can have any length. */
    private static final int MAX_LENGTH = 500;

    private final MessageService messages;
    private final String locale;
    private final boolean forReport;

    private DoctorTexts(MessageService messages, String locale, boolean forReport) {
        this.messages = messages;
        this.locale = locale;
        this.forReport = forReport;
    }

    /** In the language of whoever is asking, see {@link dev.universaladmin.localization.LocaleScope}. */
    static DoctorTexts forViewer(MessageService messages) {
        return new DoctorTexts(messages, null, false);
    }

    /** In English, whatever the server speaks: the file is for whoever is asked for help. */
    static DoctorTexts forReport(MessageService messages) {
        return new DoctorTexts(messages, "en_US", true);
    }

    /** What the line is about. */
    String name(DoctorLine line) {
        try {
            return translated(line, line.name(), List.of());
        } catch (RuntimeException | LinkageError e) {
            return line.check().toString();
        }
    }

    /** What was found and what to do about it. */
    String text(DoctorLine line) {
        try {
            return translated(line, line.result().message(), line.result().arguments().stream().map(arg -> argument(line, arg)).toList());
        } catch (RuntimeException | LinkageError e) {
            LOGGER.log(Level.FINE, "The line of the check " + line.check() + " cannot be shown", e);
            return plain(MessageKey.of("doctor.threw"), List.of(e.getClass().getSimpleName()));
        }
    }

    /** "Problem", "Hint" or "OK" - the colour alone says nothing in a log or to somebody who cannot tell them apart. */
    String status(HealthStatus status) {
        return plain(statusKey(status));
    }

    private static MessageKey statusKey(HealthStatus status) {
        return switch (status) {
            case OK -> MessageKey.of("doctor.status.ok");
            case WARN -> MessageKey.of("doctor.status.warn");
            case FAIL -> MessageKey.of("doctor.status.fail");
        };
    }

    /**
     * A text without a translation shows its key - and that can be anything,
     * the whole sentence with the address in it, if an extension passed that
     * instead of a key.
     */
    private String translated(DoctorLine line, MessageKey key, List<Object> arguments) {
        boolean unknown = forReport && !line.ownWords() && !LocaleScope.call(locale, () -> messages.has(key));
        return unknown ? plain(NOT_SHOWN) : plain(key, arguments);
    }

    private Object argument(DoctorLine line, Object argument) {
        return switch (argument) {
            case MessageKey key -> translated(line, key, List.of());
            case Harmless harmless when harmless.value() instanceof MessageKey key -> translated(line, key, List.of());
            case Harmless harmless -> value(harmless.value());
            case PrivateText text when !forReport -> text.shown();
            case PrivateText text when text.inReport() != null -> text.inReport();
            case PrivateText ignored -> plain(NOT_SHOWN);
            case Words.Text text -> plain(text.key(), text.arguments().stream().map(part -> argument(line, part)).toList());
            case Words.Name name -> messages.has(name.key()) ? plain(name.key()) : name.otherwise();
            case Words.Many many -> many.parts().stream().map(part -> String.valueOf(argument(line, part))).collect(Collectors.joining(", "));
            case null, default -> forReport && !line.ownWords() ? plain(NOT_SHOWN) : value(argument);
        };
    }

    /** Numbers stay numbers, everything else is text. */
    private static Object value(Object argument) {
        return argument instanceof Integer || argument instanceof Long || argument instanceof Double ? argument : String.valueOf(argument);
    }

    /** A text of the core itself, without its colours. */
    String plain(MessageKey key) {
        return plain(key, List.of());
    }

    private String plain(MessageKey key, List<Object> arguments) {
        Object[] filled = arguments.toArray();
        String text = locale == null ? messages.get(key, filled) : messages.get(locale, key, filled);
        String plain = PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(text))
                .replaceAll("\\s+", " ").strip();
        return plain.length() > MAX_LENGTH ? plain.substring(0, MAX_LENGTH) + "..." : plain;
    }

    /** How long something is ago - in seconds only as long as there is no minute. */
    static String ago(Instant when, Clock clock) {
        Duration ago = Duration.between(when, clock.instant());
        return DurationParser.format(ago.toMinutes() > 0 ? ago.truncatedTo(ChronoUnit.MINUTES) : ago);
    }

    /** Broken into lines a tooltip can show - the game itself never breaks one. */
    static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!line.isEmpty() && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        lines.add(line.toString());
        return lines;
    }
}
