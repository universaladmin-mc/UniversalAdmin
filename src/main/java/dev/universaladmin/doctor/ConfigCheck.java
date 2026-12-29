package dev.universaladmin.doctor;

import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingsService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Whether what is in {@code config.yml} is also what the server runs with. */
record ConfigCheck(ConfigFile file, SettingsService settings) implements DoctorCheck.Body {

    @Override
    public List<HealthResult> run() throws IOException {
        List<HealthResult> lines = new ArrayList<>();
        if (file.problem().isPresent()) {
            lines.add(HealthResult.fail("doctor.config.broken", PrivateText.of(file.problem().get())));
        } else if (file.hasUnreadEdit()) {
            lines.add(HealthResult.warn("doctor.config.edited"));
        }
        List<SettingChange> waiting = settings.waitingForRestart();
        if (!waiting.isEmpty()) {
            lines.add(HealthResult.warn("doctor.config.restart",
                    waiting.stream().map(change -> change.definition().key().configPath()).collect(Collectors.joining(", "))));
        }
        return lines.isEmpty() ? List.of(HealthResult.ok("doctor.config.ok")) : lines;
    }
}
