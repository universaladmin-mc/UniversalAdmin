package dev.universaladmin.doctor;

import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.network.NetworkRepository;
import dev.universaladmin.network.NetworkRepository.ServerRow;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The other servers of a network, from the table they all report to. Only for
 * servers with network mode on.
 *
 * @param requested whether {@code network.enabled} is set
 * @param running   whether network mode really runs - it needs a shared database
 */
record NetworkCheck(boolean requested, boolean running, Supplier<Own> own, NetworkRepository repository, Clock clock)
        implements DoctorCheck.Body {

    /**
     * This server itself.
     *
     * @param nameConfirmed {@code false} while it only has a provisional name: after a crash its entry
     *                      from before is still in the table then, under the real one
     */
    record Own(String name, boolean nameConfirmed, Instant startedAt) {
    }

    /** A server reports every five seconds. */
    private static final Duration SILENT = Duration.ofSeconds(30);
    /** After that it is one that was taken out, not one that broke down. A server that stops properly leaves the table at once. */
    private static final Duration GONE = Duration.ofDays(1);
    private static final Duration CLOCKS_APART = Duration.ofSeconds(5);

    @Override
    public List<HealthResult> run() throws Exception {
        if (!requested) {
            return List.of();
        }
        if (!running) {
            return List.of(HealthResult.fail("doctor.network.needs-server"));
        }
        // Times in the table are those of the database server.
        Duration offset = repository.clockOffset().get();
        Instant now = clock.instant().plus(offset);
        List<ServerRow> servers = repository.servers().get();
        Own self = own.get();
        Instant ownStart = self.startedAt().plus(offset);

        List<HealthResult> lines = new ArrayList<>();
        for (ServerRow server : servers) {
            Duration silent = Duration.between(server.lastSeen(), now);
            boolean maybeThisOne = server.name().equals(self.name()) || !self.nameConfirmed() && server.lastSeen().isBefore(ownStart);
            if (!maybeThisOne && silent.compareTo(SILENT) > 0 && silent.compareTo(GONE) < 0) {
                lines.add(HealthResult.warn("doctor.network.silent", PrivateText.of(server.name()), DurationParser.format(coarse(silent))));
            }
        }
        List<ServerRow> live = servers.stream().filter(server -> Duration.between(server.lastSeen(), now).compareTo(SILENT) <= 0).toList();
        if (live.stream().map(ServerRow::version).distinct().count() > 1) {
            lines.add(HealthResult.warn("doctor.network.versions", new PrivateText(
                    live.stream().map(server -> server.name() + " " + server.version()).sorted().collect(Collectors.joining(", ")),
                    live.stream().map(ServerRow::version).distinct().sorted().collect(Collectors.joining(", ")))));
        }
        if (offset.abs().compareTo(CLOCKS_APART) > 0) {
            lines.add(HealthResult.warn(offset.isNegative() ? "doctor.network.clock-ahead" : "doctor.network.clock-behind",
                    offset.abs().toSeconds()));
        }
        return lines.isEmpty() ? List.of(HealthResult.ok("doctor.network.ok", live.size())) : lines;
    }

    /** "3d" says enough, "3d 4h 12m 9s" only looks exact. */
    private static Duration coarse(Duration duration) {
        if (duration.toDays() > 0) {
            return Duration.ofDays(duration.toDays());
        }
        if (duration.toHours() > 0) {
            return Duration.ofHours(duration.toHours());
        }
        return duration.toMinutes() > 0 ? Duration.ofMinutes(duration.toMinutes()) : duration;
    }
}
