package dev.universaladmin.modules.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportQueueTest {

    private static final Instant MONDAY = Instant.parse("2026-12-28T08:00:00Z");
    private static final UUID MOD = UUID.randomUUID();
    private static final UUID ALEX = UUID.randomUUID();

    private final Report first = report(1, 0, null);
    private final Report second = report(2, 1, ALEX);
    private final Report third = report(3, 2, MOD);
    private final Report fourth = report(4, 3, null);
    private final ReportQueue queue = new ReportQueue(List.of(first, second, third, fourth));

    @Test
    void theArrowsGoRoundThroughEveryOpenReport() {
        assertEquals(2, queue.position(2));
        assertEquals(Optional.of(third), queue.after(second));
        assertEquals(Optional.of(first), queue.after(fourth));
        assertEquals(Optional.of(first), queue.before(second));
        assertEquals(Optional.of(fourth), queue.before(first));
    }

    @Test
    void theOnlyOneHasNoNeighbours() {
        ReportQueue alone = new ReportQueue(List.of(first));

        assertEquals(Optional.empty(), alone.after(first));
        assertEquals(Optional.empty(), alone.before(first));
    }

    /** It is not among the open ones any more, but its age still says where it was. */
    @Test
    void afterAClosedReportComesTheNextOneInOrder() {
        ReportQueue left = new ReportQueue(List.of(first, fourth));

        assertEquals(0, left.position(2));
        assertEquals(Optional.of(fourth), left.after(second));
        assertEquals(Optional.of(first), left.after(report(9, 9, null)));
    }

    @Test
    void whatIsToDoNextIsNobodyElsesAndNotAboutOneself() {
        assertEquals(Optional.of(third), queue.toDoAfter(first, MOD, report -> false));
        assertEquals(Optional.of(fourth), queue.toDoAfter(first, MOD, report -> report.equals(third)));
        assertEquals(Optional.empty(), new ReportQueue(List.of(second)).toDoAfter(first, MOD, report -> false));
    }

    @Test
    void theFiltersOfTheList() {
        List<Report> waiting = queue.waiting();

        assertEquals(waiting, ReportFilter.OPEN.of(waiting, MOD));
        assertEquals(List.of(third), ReportFilter.MINE.of(waiting, MOD));
        assertEquals(List.of(first, fourth), ReportFilter.FREE.of(waiting, MOD));
        Report closed = third.close(ReportStatus.RESOLVED, MOD, "Mod", null, MONDAY);
        assertEquals(List.of(), ReportFilter.MINE.of(List.of(closed), MOD));
        assertEquals(List.of(closed), ReportFilter.ALL.of(List.of(closed), MOD));
    }

    static Report report(long id, long hours, UUID handler) {
        Report report = Report.open(UUID.randomUUID(), "Paula", UUID.randomUUID(), "Alina", "griefing", null, null, null, null, null,
                MONDAY.plusSeconds(hours * 3600)).withId(id);
        return handler == null ? report : report.claim(handler, "Handler", MONDAY.plusSeconds(hours * 3600));
    }
}
