package dev.universaladmin.modules.backups;

import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingValidators;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Settings of the Inventory backups module, under {@code backups.*} in config.yml. */
public final class BackupsSettings {

    /** More often than this would fill the database without helping anyone. */
    static final Duration SHORTEST_INTERVAL = Duration.ofMinutes(1);

    public static final SettingKey<Duration> INTERVAL = SettingKey.of("backups", "backups.interval");
    public static final SettingKey<Integer> KEEP_DAYS = SettingKey.of("backups", "backups.keep-days");

    /** How much all backups of one player may take together. */
    public static final SettingKey<Integer> KEEP_MEGABYTES = SettingKey.of("backups", "backups.keep-megabytes");
    /** How long a waiting restore leaves a player alone who just joined. */
    public static final SettingKey<Duration> JOIN_DELAY = SettingKey.of("backups", "backups.restore.join-delay");

    private static final int MAX_KEEP = 200;

    private BackupsSettings() {
    }

    /** How many backups of {@code cause} are kept per player; 0 takes none. */
    public static SettingKey<Integer> keep(BackupCause cause) {
        return SettingKey.of("backups", "backups.keep." + cause.key());
    }

    static List<SettingDefinition<?>> all() {
        List<SettingDefinition<?>> all = new ArrayList<>();
        for (BackupCause cause : BackupCause.values()) {
            // By hand is a command, not something to switch off - the permission does that.
            int minimum = cause == BackupCause.MANUAL ? 1 : 0;
            all.add(SettingDefinition.builder(keep(cause), SettingTypes.INTEGER, cause.keepByDefault())
                    .description("How many backups of this kind are kept per player" + (minimum == 0 ? " (0 = never take one)." : "."))
                    .validator(SettingValidators.intRange(minimum, MAX_KEEP))
                    .build());
        }
        all.add(SettingDefinition.builder(INTERVAL, SettingTypes.DURATION, Duration.ZERO)
                .description("Also back up every online player this often if something changed (0s = off, at least 1m otherwise).")
                .validator(SettingValidators.durationRange(Duration.ZERO, Duration.ofHours(24)))
                .build());
        all.add(SettingDefinition.builder(KEEP_DAYS, SettingTypes.INTEGER, 30)
                .description("Delete backups after this many days (0 = keep them until newer ones replace them).")
                .validator(SettingValidators.intRange(0, 3650))
                .build());
        all.add(SettingDefinition.builder(KEEP_MEGABYTES, SettingTypes.INTEGER, 50)
                .description("Delete a player's oldest backups once all of theirs take more than this many MB (0 = no limit).")
                .validator(SettingValidators.intRange(0, 10_000))
                .build());
        all.add(SettingDefinition.builder(JOIN_DELAY, SettingTypes.DURATION, Duration.ofSeconds(2))
                .description("How long a waiting restore waits after its player joined, so that a plugin sharing inventories has loaded them.")
                .validator(SettingValidators.durationRange(Duration.ZERO, Duration.ofMinutes(5)))
                .build());
        return all;
    }
}
