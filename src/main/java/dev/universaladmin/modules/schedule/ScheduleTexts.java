package dev.universaladmin.modules.schedule;

import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Plans, times and durations in words - "every day at 04:00", "tomorrow at
 * 04:00", "in 3 h 12 min" - in the reader's language ({@link LocaleScope}).
 */
public final class ScheduleTexts {

    private static final Set<DayOfWeek> WORKDAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    private static final Set<DayOfWeek> WEEKEND = EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
    /** The times of day a task can set, in ticks: the ones {@code /time set} knows by name. */
    public static final Map<String, Long> TIMES_OF_DAY =
            Map.of("day", 1000L, "noon", 6000L, "evening", 12000L, "night", 13000L, "midnight", 18000L);
    /** Below this, seconds matter. */
    private static final Duration WITH_SECONDS = Duration.ofMinutes(10);

    private final MessageService messages;
    private final Supplier<String> serverLanguage;

    /** @param serverLanguage the language outside a {@link LocaleScope}, e.g. {@code de_DE} */
    public ScheduleTexts(MessageService messages, Supplier<String> serverLanguage) {
        this.messages = messages;
        this.serverLanguage = serverLanguage;
    }

    /** "every 30 minutes", "every day at 04:00 and 16:00", "Mon, Wed and Fri at 04:00", "once on 31 Dec 2026 at 23:59". */
    public String plan(SchedulePlan plan) {
        return switch (plan) {
            case SchedulePlan.Every every -> every(every.minutes());
            case SchedulePlan.Daily daily -> text("schedule.plan.daily", times(daily.times()));
            case SchedulePlan.Weekly weekly -> weekly(weekly);
            case SchedulePlan.Once once -> text("schedule.plan.once", date(once.at().toLocalDate()), once.at().toLocalTime().toString());
        };
    }

    private String every(int minutes) {
        if (minutes == 1) {
            return text("schedule.plan.every-minute");
        }
        if (minutes == 60) {
            return text("schedule.plan.every-hour");
        }
        return minutes % 60 == 0 ? text("schedule.plan.every-hours", String.valueOf(minutes / 60))
                : text("schedule.plan.every-minutes", String.valueOf(minutes));
    }

    private String weekly(SchedulePlan.Weekly weekly) {
        Set<DayOfWeek> days = weekly.days();
        String times = times(weekly.times());
        if (days.size() == 7) {
            return text("schedule.plan.daily", times);
        }
        if (days.equals(WORKDAYS)) {
            return text("schedule.plan.workdays", times);
        }
        if (days.equals(WEEKEND)) {
            return text("schedule.plan.weekend", times);
        }
        return days.size() == 1 ? text("schedule.plan.weekly", day(days.iterator().next()), times)
                : text("schedule.plan.weekdays", join(days.stream().map(this::shortDay).toList()), times);
    }

    public String times(List<LocalTime> times) {
        return join(times.stream().map(LocalTime::toString).toList());
    }

    private String join(List<String> parts) {
        return parts.size() == 1 ? parts.getFirst()
                : text("schedule.plan.and", String.join(", ", parts.subList(0, parts.size() - 1)), parts.getLast());
    }

    /** The full name of a weekday. */
    public String day(DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL_STANDALONE, locale());
    }

    private String shortDay(DayOfWeek day) {
        String name = day.getDisplayName(TextStyle.SHORT_STANDALONE, locale());
        return name.endsWith(".") ? name.substring(0, name.length() - 1) : name;
    }

    private String date(LocalDate date) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale()).format(date);
    }

    /** "today at 04:00", "tomorrow at 04:00", "on Mon, 31 Dec 2026 at 23:59". */
    public String moment(Instant instant, Instant now, ZoneId zone) {
        ZonedDateTime at = instant.atZone(zone);
        String time = at.toLocalTime().truncatedTo(ChronoUnit.MINUTES).toString();
        long days = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), at.toLocalDate());
        if (days == 0) {
            return text("schedule.time.today", time);
        }
        if (days == 1) {
            return text("schedule.time.tomorrow", time);
        }
        if (days == -1) {
            return text("schedule.time.yesterday", time);
        }
        return text("schedule.time.on", shortDay(at.getDayOfWeek()), date(at.toLocalDate()), time);
    }

    /** "04:00". */
    public String clock(Instant instant, ZoneId zone) {
        return instant.atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES).toString();
    }

    /** "3 h 12 min", "12 min", "45 s" - the two largest units; seconds only when it is close. */
    public String duration(Duration duration) {
        long seconds = Math.max(0, Math.ceilDiv(duration.toMillis(), 1000L));
        if (seconds < 60) {
            return text("schedule.time.seconds", String.valueOf(seconds));
        }
        if (seconds < WITH_SECONDS.toSeconds()) {
            return seconds % 60 == 0 ? text("schedule.time.minutes", String.valueOf(seconds / 60))
                    : text("schedule.time.minutes-seconds", String.valueOf(seconds / 60), String.valueOf(seconds % 60));
        }
        long minutes = Math.ceilDiv(seconds, 60L);
        if (minutes < 60) {
            return text("schedule.time.minutes", String.valueOf(minutes));
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return minutes % 60 == 0 ? text("schedule.time.hours", String.valueOf(hours))
                    : text("schedule.time.hours-minutes", String.valueOf(hours), String.valueOf(minutes % 60));
        }
        return hours % 24 == 0 ? text("schedule.time.days", String.valueOf(hours / 24))
                : text("schedule.time.days-hours", String.valueOf(hours / 24), String.valueOf(hours % 24));
    }

    /** What a task does, in one line: "Restart with warnings 15 min, 5 min and 1 min before". */
    public String action(TaskAction action) {
        return switch (action) {
            case TaskAction.Announcement announcement -> text("schedule.what.announcement."
                    + announcement.channel().name().toLowerCase(Locale.ROOT), String.valueOf(announcement.texts().size()));
            case TaskAction.Shutdown shutdown -> {
                String base = shutdown.restart() ? "schedule.what.restart" : "schedule.what.stop";
                yield shutdown.warnings().isEmpty() ? text(base + "-now") : text(base, warnings(shutdown.warnings()));
            }
            case TaskAction.Maintenance maintenance -> text(!maintenance.on() ? "schedule.what.maintenance-off"
                    : maintenance.kick() ? "schedule.what.maintenance-on-kick" : "schedule.what.maintenance-on");
            case TaskAction.ClearChat ignored -> text("schedule.what.clear-chat");
            case TaskAction.ClearEntities clear -> text("schedule.what.clear-entities", group(clear.group()), world(clear.world()));
            case TaskAction.WorldSettings world -> text("schedule.what.world", worldSettings(world), world(world.world()));
            case TaskAction.Commands commands -> text("schedule.what.commands", String.valueOf(commands.commands().size()));
        };
    }

    private String worldSettings(TaskAction.WorldSettings world) {
        List<String> parts = new ArrayList<>();
        if (world.time() != null) {
            parts.add(text("schedule.what.world-time", timeOfDay(world.time()).map(id -> text("schedule.form.times-of-day." + id))
                    .orElse(String.valueOf(world.time()))));
        }
        if (world.weather() != null) {
            parts.add(text("schedule.what.world-weather", text("schedule.form.weathers." + world.weather().name().toLowerCase(Locale.ROOT))));
        }
        if (world.difficulty() != null) {
            parts.add(text("schedule.what.world-difficulty", text("worlds.difficulty." + world.difficulty().name().toLowerCase(Locale.ROOT))));
        }
        return String.join(", ", parts);
    }

    /** The name of {@code ticks} in {@link #TIMES_OF_DAY}. */
    public static Optional<String> timeOfDay(long ticks) {
        return TIMES_OF_DAY.entrySet().stream().filter(entry -> entry.getValue() == ticks).map(Map.Entry::getKey).findFirst();
    }

    public String warnings(List<Integer> seconds) {
        return join(seconds.stream().map(value -> duration(Duration.ofSeconds(value))).toList());
    }

    public String group(TaskAction.EntityGroup group) {
        return text("schedule.group." + group.name().toLowerCase(Locale.ROOT));
    }

    public String world(String name) {
        return name == null ? text("schedule.all-worlds") : name;
    }

    private Locale locale() {
        String language = LocaleScope.current();
        return Locale.forLanguageTag((language == null ? serverLanguage.get() : language).replace('_', '-'));
    }

    private String text(String key, Object... args) {
        return messages.get(MessageKey.of(key), args);
    }
}
