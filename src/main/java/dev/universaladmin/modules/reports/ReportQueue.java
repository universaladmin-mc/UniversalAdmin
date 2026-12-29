package dev.universaladmin.modules.reports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The open reports as a round: whoever waits longest first, after the last one
 * comes the first again.
 *
 * @param waiting see {@link ReportService#waiting}
 */
public record ReportQueue(List<Report> waiting) {

    /** The place of a report, counted from 1; {@code 0} if it is not open. */
    public int position(long id) {
        for (int i = 0; i < waiting.size(); i++) {
            if (waiting.get(i).id() == id) {
                return i + 1;
            }
        }
        return 0;
    }

    /** The next open one after {@code report}, or none if there is no other. */
    public Optional<Report> after(Report report) {
        return after(report, next -> true);
    }

    public Optional<Report> before(Report report) {
        int position = position(report.id());
        List<Report> others = others(report);
        return others.isEmpty() ? Optional.empty() : Optional.of(others.get(position < 2 ? others.size() - 1 : position - 2));
    }

    /**
     * What {@code staffId} goes on with once {@code done} is closed: the next
     * report nobody else handles and that is not about themselves.
     */
    public Optional<Report> toDoAfter(Report done, UUID staffId, Predicate<Report> theirOwn) {
        return after(done, next -> (next.handlerId() == null || next.handlerId().equals(staffId)) && !theirOwn.test(next));
    }

    private Optional<Report> after(Report report, Predicate<Report> which) {
        List<Report> candidates = others(report).stream().filter(which).toList();
        return candidates.stream().filter(next -> isAfter(next, report)).findFirst().or(() -> candidates.stream().findFirst());
    }

    private List<Report> others(Report report) {
        return waiting.stream().filter(other -> other.id() != report.id()).toList();
    }

    private static boolean isAfter(Report next, Report report) {
        int age = next.createdAt().compareTo(report.createdAt());
        return age > 0 || age == 0 && next.id() > report.id();
    }
}
