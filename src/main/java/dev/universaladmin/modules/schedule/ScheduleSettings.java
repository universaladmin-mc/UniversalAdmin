package dev.universaladmin.modules.schedule;

import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingsService;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/** Settings of the Schedule module, under {@code schedule.*} in config.yml. */
public final class ScheduleSettings {

    public static final SettingKey<String> TIME_ZONE = SettingKey.of("schedule", "schedule.time-zone");
    public static final SettingKey<Boolean> CONSOLE_COMMANDS = SettingKey.of("schedule", "schedule.console-commands");
    public static final SettingKey<Boolean> AUDIT_ANNOUNCEMENTS = SettingKey.of("schedule", "schedule.audit-announcements");

    private ScheduleSettings() {
    }

    static List<SettingDefinition<?>> all() {
        return List.of(
                SettingDefinition.builder(TIME_ZONE, SettingTypes.STRING, "")
                        .description("Time zone the times of the schedule are in, e.g. Europe/Berlin. Empty: the server's own.")
                        .validator(value -> value.isBlank() || zone(value).isPresent() ? Optional.empty()
                                : Optional.of("must be a time zone such as Europe/Berlin, or empty (was '" + value + "')"))
                        .build(),
                // As powerful as the console: whoever may edit config.yml decides, not whoever may open the menu.
                SettingDefinition.builder(CONSOLE_COMMANDS, SettingTypes.BOOLEAN, false)
                        .description("Allow scheduled tasks that run console commands. Whoever may create them "
                                + "(universaladmin.schedule.commands) can do everything the console can.")
                        .sensitive(true)
                        .build(),
                SettingDefinition.builder(AUDIT_ANNOUNCEMENTS, SettingTypes.BOOLEAN, true)
                        .description("Record scheduled announcements in the audit log. Off: only when one failed is in the menu.")
                        .build());
    }

    /** The configured time zone, or the server's own. */
    static ZoneId zone(SettingsService settings) {
        String configured = settings.get(TIME_ZONE);
        return configured == null || configured.isBlank() ? ZoneId.systemDefault() : zone(configured).orElseGet(ZoneId::systemDefault);
    }

    private static Optional<ZoneId> zone(String name) {
        try {
            return Optional.of(ZoneId.of(name.trim()));
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }
}
