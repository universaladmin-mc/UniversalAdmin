package dev.universaladmin.modules.backups;

import dev.universaladmin.core.time.DurationParser;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** How the module writes points in time. */
public final class BackupTimes {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private BackupTimes() {
    }

    /** With seconds: two backups of a fight can be moments apart. */
    public static String date(Instant time) {
        return DATE_TIME.format(time);
    }

    /** How long ago {@code time} was - "45s", "3h 2m", "2d 4h" - without units too small to matter. */
    public static String age(Instant time) {
        return age(Duration.between(time, Instant.now()));
    }

    static String age(Duration age) {
        long seconds = Math.max(0, age.toSeconds());
        long unit = seconds >= Duration.ofDays(1).toSeconds() ? 3600 : seconds >= 3600 ? 60 : 1;
        return DurationParser.format(Duration.ofSeconds(seconds - seconds % unit));
    }
}
