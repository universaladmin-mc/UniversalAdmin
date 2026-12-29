package dev.universaladmin.doctor;

import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.config.ConfigFile.Problem;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.settings.YamlSettingsService.UnusableValue;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Whether what is in {@code config.yml} is also what the server runs with.
 *
 * @param unusable the values that cannot be used, so that others apply
 */
record ConfigCheck(ConfigFile file, SettingsService settings, Supplier<List<UnusableValue>> unusable) implements DoctorCheck.Body {

    private static final Set<SettingKey<?>> SERVER = Set.of(CoreSettings.DATABASE_HOST, CoreSettings.DATABASE_PORT, CoreSettings.DATABASE_NAME);
    /** More than that is one mistake that hit a whole section. */
    private static final int MAX_LINES = 5;

    @Override
    public List<HealthResult> run() throws IOException {
        List<HealthResult> lines = new ArrayList<>();
        if (file.problem().isPresent()) {
            lines.add(HealthResult.fail(file.usingDefaults() ? "doctor.config.broken-defaults" : "doctor.config.broken",
                    reason(file.problem().get())));
        } else {
            lines.addAll(ignored());
            if (file.hasUnreadEdit()) {
                lines.add(HealthResult.warn("doctor.config.edited"));
            }
        }
        List<SettingChange> waiting = settings.waitingForRestart();
        if (!waiting.isEmpty()) {
            lines.add(HealthResult.warn("doctor.config.restart",
                    waiting.stream().map(change -> change.definition().key().configPath()).collect(Collectors.joining(", "))));
        }
        return lines.isEmpty() ? List.of(HealthResult.ok("doctor.config.ok")) : lines;
    }

    private static Words.Text reason(Problem problem) {
        return switch (problem.kind()) {
            case MISTAKE -> problem.line() > 0
                    ? new Words.Text(MessageKey.of("doctor.config.reason.mistake-at"), List.of(problem.line(), problem.column()))
                    : new Words.Text(MessageKey.of("doctor.config.reason.mistake"), List.of());
            case EMPTY -> new Words.Text(MessageKey.of("doctor.config.reason.empty"), List.of());
            case UNREADABLE -> new Words.Text(MessageKey.of("doctor.config.reason.unreadable"), List.of());
        };
    }

    private List<HealthResult> ignored() {
        List<UnusableValue> values = unusable.get().stream()
                .sorted(Comparator.comparing((UnusableValue value) -> !choosesTheDatabase(value)).thenComparing(ConfigCheck::path))
                .toList();
        List<HealthResult> lines = new ArrayList<>();
        for (UnusableValue value : values.subList(0, Math.min(MAX_LINES, values.size()))) {
            lines.add(ignored(value));
        }
        if (values.size() > MAX_LINES) {
            lines.add(HealthResult.warn("doctor.config.ignored-more", values.size() - MAX_LINES));
        }
        return lines;
    }

    private HealthResult ignored(UnusableValue value) {
        String path = path(value);
        if (choosesTheDatabase(value)) {
            return value.used() == null || value.used().equals(value.next())
                    ? HealthResult.fail("doctor.config.ignored-database", path, applied(value.used()))
                    : HealthResult.fail("doctor.config.ignored-database-later", path, applied(value.used()), applied(value.next()));
        }
        return HealthResult.warn("doctor.config.ignored", path, applied(value.used()));
    }

    /**
     * Whether another value means another, empty database: players seem to be
     * unbanned, and everything is saved in the wrong place. The port of a
     * database server means nothing to somebody who uses SQLite.
     */
    private boolean choosesTheDatabase(UnusableValue value) {
        SettingKey<?> key = value.definition().key();
        return key.equals(CoreSettings.DATABASE_TYPE) || switch (settings.get(CoreSettings.DATABASE_TYPE)) {
            case SQLITE -> key.equals(CoreSettings.DATABASE_FILE);
            case MYSQL -> SERVER.contains(key);
        };
    }

    /** On the page only: the report says for every setting on its own what may be shown. */
    private static PrivateText applied(String value) {
        return PrivateText.of(value == null ? "******" : value.isEmpty() ? "\"\"" : value);
    }

    private static String path(UnusableValue value) {
        return value.definition().key().configPath();
    }
}
