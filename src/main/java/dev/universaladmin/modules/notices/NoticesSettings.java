package dev.universaladmin.modules.notices;

import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingValidators;
import java.time.Duration;

/** Settings of the notices, under {@code notices.*} in config.yml. */
final class NoticesSettings {

    static final SettingKey<Duration> WAIT_FOR = SettingKey.of("notices", "notices.wait-for");

    private NoticesSettings() {
    }

    static SettingDefinition<Duration> waitFor() {
        return SettingDefinition.builder(WAIT_FOR, SettingTypes.DURATION, Duration.ofDays(90))
                .description("How long warnings and answers to reports wait for a player who was offline (0s: they are not told later).")
                .validator(SettingValidators.durationRange(Duration.ZERO, NoticeService.KEPT))
                .build();
    }
}
