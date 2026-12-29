package dev.universaladmin.modules.schedule;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.Words;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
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
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;

/**
 * Plans, times and durations in words - "every day at 04:00", "tomorrow at
 * 04:00", "in 3 h 12 min" - in the reader's language ({@link LocaleScope}).
 */
public final class ScheduleTexts {

    private static final Set<DayOfWeek> WORKDAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    private static final Set<DayOfWeek> WEEKEND = EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

    private final MessageService messages;
    private final Words words;
    private final TaskKindRegistry kinds;
    private final Supplier<String> serverLanguage;
    private final Logger logger;

    /** @param serverLanguage the language outside a {@link LocaleScope}, e.g. {@code de_DE} */
    public ScheduleTexts(MessageService messages, TaskKindRegistry kinds, Supplier<String> serverLanguage, Logger logger) {
        this.messages = messages;
        this.words = new Words(messages);
        this.kinds = kinds;
        this.serverLanguage = serverLanguage;
        this.logger = logger;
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
                : text("schedule.plan.weekdays", words.list(days.stream().map(this::shortDay).toList()), times);
    }

    public String times(List<LocalTime> times) {
        return words.list(times.stream().map(LocalTime::toString).toList());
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

    /** "3 h 12 min". */
    public String duration(Duration duration) {
        return words.duration(duration);
    }

    /** The name of a kind of task; of one nobody offers (any more) its id. */
    public String kind(Key id) {
        return kinds.get(id).map(kind -> messages.get(kind.name())).orElseGet(id::toString);
    }

    /** What a task does, in one line: "Restart, with warnings 15 min and 1 min before". */
    public String summary(ScheduledTask task) {
        return kinds.get(task.kind()).map(kind -> ask(kind, () -> kind.summary(task.options()), kind(kind.id())))
                .orElseGet(() -> text("schedule.kind-unknown", task.kind().toString()));
    }

    /** More about what a task does, for its page. */
    public List<Component> details(ScheduledTask task) {
        return kinds.get(task.kind()).map(kind -> ask(kind, () -> kind.details(task.options()), List.<Component>of())).orElse(List.of());
    }

    /** An extension whose kind fails must not take the list of all tasks with it. */
    private <T> T ask(TaskKind kind, Supplier<T> question, T otherwise) {
        try {
            return question.get();
        } catch (RuntimeException | LinkageError e) {
            logger.log(Level.WARNING, e, () -> "The kind of scheduled task " + kind.id() + " could not describe a task");
            return otherwise;
        }
    }

    private Locale locale() {
        String language = LocaleScope.current();
        return Locale.forLanguageTag((language == null ? serverLanguage.get() : language).replace('_', '-'));
    }

    private String text(String key, Object... args) {
        return messages.get(MessageKey.of(key), args);
    }
}
