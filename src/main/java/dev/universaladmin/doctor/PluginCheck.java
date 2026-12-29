package dev.universaladmin.doctor;

import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.doctor.PluginErrors.Count;
import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.health.HealthResult;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

/** Plugins that are installed but not running, and plugins that keep throwing errors. */
record PluginCheck(Callable<ServerFacts> facts, PluginErrors errors, Clock clock) implements DoctorCheck.Body {

    /** On a server where everything fails the first ones are enough to start with. */
    private static final int MAX_LINES = 8;

    @Override
    public List<HealthResult> run() throws Exception {
        List<PluginFact> stopped = facts.call().plugins().stream().filter(plugin -> !plugin.running()).toList();
        List<HealthResult> lines = new ArrayList<>();
        for (PluginFact plugin : stopped) {
            if (plugin.needsUniversalAdmin()) {
                lines.add(HealthResult.fail("doctor.plugins.extension-stopped", plugin.name(), plugin.version()));
            }
        }
        String others = stopped.stream().filter(plugin -> !plugin.needsUniversalAdmin()).map(PluginFact::name)
                .collect(Collectors.joining(", "));
        if (!others.isEmpty()) {
            lines.add(HealthResult.warn("doctor.plugins.stopped", others));
        }
        List<Count> counts = errors.counts();
        for (Count count : counts.subList(0, Math.min(MAX_LINES, counts.size()))) {
            lines.add(HealthResult.warn("doctor.plugins.errors", count.plugin(), count.errors(), count.last(), ago(count)));
        }
        if (counts.size() > MAX_LINES) {
            lines.add(HealthResult.warn("doctor.plugins.errors-more", counts.size() - MAX_LINES));
        }
        return lines.isEmpty() ? List.of(HealthResult.ok("doctor.plugins.ok")) : lines;
    }

    private String ago(Count count) {
        Duration ago = Duration.between(count.when(), clock.instant());
        return DurationParser.format(ago.toMinutes() > 0 ? Duration.ofMinutes(ago.toMinutes()) : ago);
    }
}
