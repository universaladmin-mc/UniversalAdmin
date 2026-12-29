package dev.universaladmin.doctor;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.health.HealthStatus;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** What the doctor found, worst first; lines of the same weight stay in the order of the checks. */
public record DoctorReport(List<DoctorLine> lines) {

    public DoctorReport {
        lines = lines.stream()
                .sorted(Comparator.comparing((DoctorLine line) -> line.result().status()).reversed())
                .toList();
    }

    /** What the server owner should do something about. */
    public List<DoctorLine> findings() {
        return lines.stream().filter(line -> line.result().status() != HealthStatus.OK).toList();
    }

    /** The green lines of the checks that found nothing at all. */
    public List<DoctorLine> fine() {
        Set<Key> notFine = findings().stream().map(DoctorLine::check).collect(Collectors.toSet());
        return lines.stream().filter(line -> !notFine.contains(line.check())).toList();
    }

    public List<DoctorLine> with(HealthStatus status) {
        return lines.stream().filter(line -> line.result().status() == status).toList();
    }
}
