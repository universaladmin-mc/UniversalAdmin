package dev.universaladmin.modules.moderation;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.time.DurationParseException;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.MuteKind;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.CommandSender;

/**
 * Pure presentation formatting shared by the enforcement messages and the
 * GUI - no logic beyond turning an {@link Instant} into text. Date/time
 * style (24h vs. 12h, which date order) and whether to show the server's
 * time zone are both configurable via {@link ModerationSettings#EXPIRY_DATE_PATTERN}/
 * {@link ModerationSettings#EXPIRY_SHOW_TIMEZONE} rather than hardcoded, and
 * re-read on every call (not cached) so a changed setting takes effect
 * immediately after {@code /admin reload}, same as every other setting.
 */
public final class ModerationFormat {

    /** What an IP ban without a player is called for those who may not see addresses. */
    public static final MessageKey IP_ADDRESS = MessageKey.of("moderation.ip-address");

    private ModerationFormat() {
    }

    /** {@code presets} without "permanent" - for a temporary punishment, which refuses it. */
    public static List<String> temporary(List<String> presets) {
        return presets.stream().filter(preset -> {
            try {
                return DurationParser.parse(preset).isPresent();
            } catch (DurationParseException e) {
                // A typo in the config is told apart where the duration is used.
                return true;
            }
        }).toList();
    }

    /** A single absolute timestamp (e.g. "created at"), or {@code "-"} for {@code null}. */
    public static String instant(Instant instant, SettingsService settings) {
        if (instant == null) {
            return "-";
        }
        String formatted = shortInstant(instant, settings);
        return settings.get(ModerationSettings.EXPIRY_SHOW_TIMEZONE) ? formatted + " (" + ZoneId.systemDefault() + ")" : formatted;
    }

    /** {@link #instant} without the time zone, for lists: there it would be behind every line. */
    public static String shortInstant(Instant instant, SettingsService settings) {
        return formatterFor(settings, ZoneId.systemDefault()).format(instant);
    }

    /**
     * Who was punished, as {@code reader} may know them
     * ({@link PlayerNames#shownTo}) - or as they asked for them. An IP ban without a player
     * ({@link Punishment#withoutPlayer()}) is stored under its address, which
     * only {@code seesAddresses} ({@link ModerationPermissions#ADDRESSES}) may
     * read.
     *
     * @param asked the player whose punishments these are, {@code null} if they are those of everybody
     */
    public static String targetName(
            Punishment punishment, CommandSender reader, PlayerRef asked, boolean seesAddresses, MessageService messages) {
        if (!punishment.withoutPlayer()) {
            return PlayerNames.shownTo(reader, asked, punishment.targetId(), punishment.targetLastKnownName());
        }
        return seesAddresses && punishment.targetIp() != null ? punishment.targetIp() : messages.get(IP_ADDRESS);
    }

    /** The localized type of a punishment, with the kind of a chat- or voice-only mute: "Mute (voice chat only)". */
    public static String typeName(Punishment punishment, MessageService messages) {
        String type = messages.get(MessageKey.of(
                "moderation.type." + punishment.type().name().toLowerCase(Locale.ROOT).replace('_', '-')));
        return type + muteKindNote(punishment, messages);
    }

    /** {@code " (voice chat only)"}/{@code " (chat only)"} for a mute that is not a full one, else empty. */
    public static String muteKindNote(Punishment punishment, MessageService messages) {
        if (!punishment.isMute() || punishment.muteKind() == MuteKind.FULL) {
            return "";
        }
        String kind = messages.get(MessageKey.of(punishment.muteKind() == MuteKind.CHAT
                ? "moderation.mute-kind.chat" : "moderation.mute-kind.voice"));
        return " (" + kind + ")";
    }

    /**
     * An expiry timestamp: the localized "Permanent" text for {@code null},
     * otherwise the absolute date/time (see {@link #instant}) followed by a
     * remaining-time breakdown in parentheses, e.g.
     * {@code "2026-09-15 14:30 (Europe/Berlin) (in 3mo 2d 5h 12m)"}.
     */
    public static String expiry(Instant expiresAt, SettingsService settings, MessageService messages) {
        if (expiresAt == null) {
            return messages.get(MessageKey.of("moderation.gui.permanent"));
        }
        String absolute = instant(expiresAt, settings);
        String relative = remaining(expiresAt, messages);
        return absolute + " (" + relative + ")";
    }

    /**
     * "in 3mo 2d 5h 12m" / "expired" style countdown, cascading from months
     * down to minutes - each unit's remainder carries into the next, so this
     * is an accurate calendar breakdown (via {@link ChronoUnit} on {@link
     * ZonedDateTime}), not a naive division of total seconds (which would
     * get "months" wrong since months aren't a fixed length). Zero-value
     * units are omitted entirely, except minutes, which always shows (even
     * "0m") so the string is never empty for an imminent expiry.
     */
    public static String remaining(Instant expiresAt, MessageService messages) {
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime end = expiresAt.atZone(zone);
        if (!end.isAfter(now)) {
            return messages.get(MessageKey.of("moderation.gui.expired"));
        }

        long months = ChronoUnit.MONTHS.between(now, end);
        ZonedDateTime cursor = now.plusMonths(months);
        long weeks = ChronoUnit.WEEKS.between(cursor, end);
        cursor = cursor.plusWeeks(weeks);
        long days = ChronoUnit.DAYS.between(cursor, end);
        cursor = cursor.plusDays(days);
        long hours = ChronoUnit.HOURS.between(cursor, end);
        cursor = cursor.plusHours(hours);
        long minutes = ChronoUnit.MINUTES.between(cursor, end);

        List<String> parts = new ArrayList<>();
        addIfPositive(parts, months, "moderation.gui.time-unit.months", messages);
        addIfPositive(parts, weeks, "moderation.gui.time-unit.weeks", messages);
        addIfPositive(parts, days, "moderation.gui.time-unit.days", messages);
        addIfPositive(parts, hours, "moderation.gui.time-unit.hours", messages);
        parts.add(messages.get(MessageKey.of("moderation.gui.time-unit.minutes"), minutes));

        return messages.get(MessageKey.of("moderation.gui.time-remaining"), String.join(" ", parts));
    }

    private static void addIfPositive(List<String> parts, long amount, String unitKey, MessageService messages) {
        if (amount > 0) {
            parts.add(messages.get(MessageKey.of(unitKey), amount));
        }
    }

    private static DateTimeFormatter formatterFor(SettingsService settings, ZoneId zone) {
        String pattern = settings.get(ModerationSettings.EXPIRY_DATE_PATTERN);
        try {
            return DateTimeFormatter.ofPattern(pattern, Locale.ROOT).withZone(zone);
        } catch (IllegalArgumentException e) {
            // ModerationSettings' own validator rejects a bad pattern before
            // it can ever reach here - this is only reachable if config.yml
            // was hand-edited between validation and this read, same
            // "never crash on a bad value" fallback every setting gets.
            return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT).withZone(zone);
        }
    }
}
