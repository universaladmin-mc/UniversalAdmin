package dev.universaladmin.telemetry;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

/**
 * One heartbeat for each official extension that is running, so that the
 * project knows how many servers use it. The same seven fields as
 * UniversalAdmin's own ({@link TelemetryPayload}) and the same switch - an
 * extension has none of its own, and needs none: it sends nothing itself.
 *
 * <p>Each one is reported on its own, so that the reports of one server do not
 * say that they belong together: with a random id of its own
 * ({@link InstallationIdentityStore#loadOrCreate(String)}), at times drawn for
 * it alone, and never two in the same minute.
 *
 * <p>{@link #tick()} runs on {@link TelemetryScheduler}'s only thread.
 */
final class ExtensionTelemetry {

    private final TelemetryService service;
    private final InstallationIdentityStore identities;
    private final TelemetryEnvironment environment;
    private final Supplier<List<CountedExtension>> running;
    private final Duration interval;
    private final RandomGenerator random;
    private final Clock clock;
    /** When the next heartbeat of each extension is due, per plugin id. */
    private final Map<String, Instant> due = new HashMap<>();

    ExtensionTelemetry(TelemetryService service, InstallationIdentityStore identities, TelemetryEnvironment environment,
            Supplier<List<CountedExtension>> running, Duration interval, RandomGenerator random, Clock clock) {
        this.service = service;
        this.identities = identities;
        this.environment = environment;
        this.running = running;
        this.interval = interval;
        this.random = random;
        this.clock = clock;
    }

    /** Once a minute. Sends at most one heartbeat. */
    void tick() {
        if (!service.isEnabled()) {
            // Switched on again, everything is drawn anew instead of being overdue at once.
            due.clear();
            return;
        }
        Instant now = clock.instant();
        Map<String, CountedExtension> extensions = running.get().stream()
                .collect(Collectors.toMap(CountedExtension::pluginId, extension -> extension, (one, other) -> one));
        due.keySet().retainAll(extensions.keySet());
        extensions.keySet().forEach(id -> due.computeIfAbsent(id, added -> now.plus(firstDelay())));

        Optional<String> next = due.entrySet().stream().filter(entry -> !entry.getValue().isAfter(now))
                .min(Comparator.comparing(Map.Entry<String, Instant>::getValue)).map(Map.Entry::getKey);
        next.ifPresent(id -> {
            due.put(id, now.plus(TelemetryScheduler.jittered(interval, random)));
            CountedExtension extension = extensions.get(id);
            service.send(players -> TelemetryPayload.of(extension, identities.loadOrCreate(id), environment, players));
        });
    }

    /** Anywhere within the first interval, not together with the others that were started with it. */
    private Duration firstDelay() {
        return TelemetryScheduler.INITIAL_DELAY.plusMillis(random.nextLong(interval.toMillis() + 1));
    }
}
