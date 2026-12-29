package dev.universaladmin.modules.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.reports.ReportService.CreateResult;
import dev.universaladmin.modules.reports.ReportService.HandedOver;
import dev.universaladmin.modules.reports.ReportService.UpdateResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ReportServiceTest {

    private static final UUID REPORTER = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();
    private static final UUID STAFF = UUID.randomUUID();

    private final MutableClock clock = new MutableClock(Instant.parse("2026-10-01T12:00:00Z"));
    private final FakeReportRepository repository = new FakeReportRepository();
    private final Set<UUID> topStaff = new HashSet<>();
    private final ReportService service = new ReportService(repository, clock, topStaff::contains);

    @Test
    void acceptsAReportAndStoresItAsOpen() {
        CreateResult result = service.create(draft(REPORTER, TARGET), Duration.ofSeconds(60), 3).join();

        Report report = assertInstanceOf(CreateResult.Created.class, result).report();
        assertTrue(report.id() > 0);
        assertEquals(ReportStatus.OPEN, report.status());
        assertEquals(1, service.openCount().join());
    }

    @Test
    void rejectsReportingYourself() {
        CreateResult result = service.create(draft(REPORTER, REPORTER), Duration.ZERO, 0).join();

        assertEquals(ReportService.Rejection.SELF, assertInstanceOf(CreateResult.Rejected.class, result).reason());
    }

    @Test
    void enforcesTheCooldownBetweenTwoReportsOfTheSamePlayer() {
        service.create(draft(REPORTER, TARGET), Duration.ofSeconds(60), 0).join();
        clock.advance(Duration.ofSeconds(20));

        CreateResult tooSoon = service.create(draft(REPORTER, UUID.randomUUID()), Duration.ofSeconds(60), 0).join();
        CreateResult.Rejected rejected = assertInstanceOf(CreateResult.Rejected.class, tooSoon);
        assertEquals(ReportService.Rejection.COOLDOWN, rejected.reason());
        assertEquals(Duration.ofSeconds(40), rejected.retryAfter());

        clock.advance(Duration.ofSeconds(40));
        assertInstanceOf(CreateResult.Created.class, service.create(draft(REPORTER, TARGET), Duration.ofSeconds(60), 0).join());
    }

    @Test
    void limitsHowManyOpenReportsOnePlayerMayHave() {
        service.create(draft(REPORTER, TARGET), Duration.ZERO, 2).join();
        service.create(draft(REPORTER, TARGET), Duration.ZERO, 2).join();

        CreateResult third = service.create(draft(REPORTER, TARGET), Duration.ZERO, 2).join();

        assertEquals(ReportService.Rejection.TOO_MANY_OPEN, assertInstanceOf(CreateResult.Rejected.class, third).reason());
    }

    @Test
    void aClosedReportNoLongerCountsTowardsTheLimit() {
        Report first = ((CreateResult.Created) service.create(draft(REPORTER, TARGET), Duration.ZERO, 1).join()).report();
        service.close(first.id(), ReportStatus.RESOLVED, STAFF, "Mod", "handled").join();

        assertInstanceOf(CreateResult.Created.class, service.create(draft(REPORTER, TARGET), Duration.ZERO, 1).join());
    }

    @Test
    void claimThenResolveRecordsTheHandlerAndNote() {
        Report report = ((CreateResult.Created) service.create(draft(REPORTER, TARGET), Duration.ZERO, 0).join()).report();

        Report claimed = assertInstanceOf(UpdateResult.Updated.class, service.claim(report.id(), STAFF, "Mod").join()).report();
        assertEquals(ReportStatus.CLAIMED, claimed.status());
        assertEquals("Mod", claimed.handlerName());

        Report resolved = assertInstanceOf(UpdateResult.Updated.class,
                service.close(report.id(), ReportStatus.RESOLVED, STAFF, "Mod", "Warned the player").join()).report();
        assertEquals(ReportStatus.RESOLVED, resolved.status());
        assertEquals("Warned the player", resolved.resolution());
        assertEquals(0, service.openCount().join());
    }

    @Test
    void aClosedReportCannotBeClaimedOrClosedAgain() {
        Report report = ((CreateResult.Created) service.create(draft(REPORTER, TARGET), Duration.ZERO, 0).join()).report();
        service.close(report.id(), ReportStatus.REJECTED, STAFF, "Mod", null).join();

        assertInstanceOf(UpdateResult.AlreadyClosed.class, service.claim(report.id(), STAFF, "Mod").join());
        assertInstanceOf(UpdateResult.AlreadyClosed.class, service.close(report.id(), ReportStatus.RESOLVED, STAFF, "Mod", null).join());
    }

    /** A helper could reject the report about themselves, and nobody would have seen it. */
    @Test
    void aReportAboutOneselfIsForSomebodyElse() {
        Report report = ((CreateResult.Created) service.create(draft(REPORTER, STAFF), Duration.ZERO, 0).join()).report();

        assertTrue(service.isTheirOwn(report, STAFF));
        assertInstanceOf(UpdateResult.AboutThemselves.class, service.claim(report.id(), STAFF, "Mod").join());
        assertInstanceOf(UpdateResult.AboutThemselves.class, service.close(report.id(), ReportStatus.REJECTED, STAFF, "Mod", null).join());
        assertEquals(ReportStatus.OPEN, service.find(report.id()).join().orElseThrow().status());

        assertInstanceOf(UpdateResult.Updated.class, service.claim(report.id(), UUID.randomUUID(), "Alex").join());
        assertInstanceOf(UpdateResult.AboutThemselves.class, service.close(report.id(), ReportStatus.RESOLVED, STAFF, "Mod", null).join());
    }

    /** With nobody above them, nobody else could ever handle it. */
    @Test
    void anOwnerHandlesAReportAboutThemselves() {
        topStaff.add(STAFF);
        Report report = ((CreateResult.Created) service.create(draft(REPORTER, STAFF), Duration.ZERO, 0).join()).report();

        assertInstanceOf(UpdateResult.Updated.class, service.claim(report.id(), STAFF, "Owner").join());
        assertInstanceOf(UpdateResult.Updated.class, service.close(report.id(), ReportStatus.REJECTED, STAFF, "Owner", null).join());
    }

    /** The console and Discord have no player id, so no report is about them. */
    @Test
    void somebodyWithoutAPlayerHandlesEveryReport() {
        Report report = ((CreateResult.Created) service.create(draft(REPORTER, TARGET), Duration.ZERO, 0).join()).report();

        assertInstanceOf(UpdateResult.Updated.class, service.close(report.id(), ReportStatus.RESOLVED, null, "CONSOLE", null).join());
    }

    /** Read as open, closed by someone else a moment later: the claim must not open it again. */
    @Test
    void whoClosesFirstDecides() {
        Report report = ((CreateResult.Created) service.create(draft(REPORTER, TARGET), Duration.ZERO, 0).join()).report();
        repository.afterRead = () -> service.close(report.id(), ReportStatus.RESOLVED, STAFF, "Mod", "banned").join();

        UpdateResult claimed = service.claim(report.id(), UUID.randomUUID(), "Alex").join();

        assertEquals(ReportStatus.RESOLVED, assertInstanceOf(UpdateResult.AlreadyClosed.class, claimed).report().status());
        assertEquals("banned", service.find(report.id()).join().orElseThrow().resolution());
    }

    /** /report twice in the same moment: the second must not slip through while the first still asks the database. */
    @Test
    void theCooldownCountsWhileAReportIsBeingFiled() {
        CompletableFuture<Integer> counting = new CompletableFuture<>();
        repository.openCount = counting;
        CompletableFuture<CreateResult> first = service.create(draft(REPORTER, TARGET), Duration.ofSeconds(60), 3);
        CompletableFuture<CreateResult> second = service.create(draft(REPORTER, TARGET), Duration.ofSeconds(60), 3);
        counting.complete(0);

        assertInstanceOf(CreateResult.Created.class, first.join());
        assertEquals(ReportService.Rejection.COOLDOWN, assertInstanceOf(CreateResult.Rejected.class, second.join()).reason());
    }

    @Test
    void aReportThatCouldNotBeStoredStartsNoCooldown() {
        repository.openCount = CompletableFuture.failedFuture(new IllegalStateException("database is away"));
        assertThrows(CompletionException.class, () -> service.create(draft(REPORTER, TARGET), Duration.ofSeconds(60), 3).join());

        repository.openCount = null;
        assertInstanceOf(CreateResult.Created.class, service.create(draft(REPORTER, TARGET), Duration.ofSeconds(60), 3).join());
    }

    /** Whoever worked on it went on working on it, and both wrote to the player. */
    @Test
    void takingOverTellsTheOneItIsTakenFrom() {
        List<HandedOver> told = new ArrayList<>();
        service.onHandedOver(told::add);
        Report report = file(TARGET);
        UUID alex = UUID.randomUUID();

        service.claim(report.id(), STAFF, "Mod").join();
        assertEquals(List.of(), told);

        service.claim(report.id(), alex, "Alex").join();
        assertEquals(1, told.size());
        assertEquals(STAFF, told.get(0).from());
        assertEquals("Alex", told.get(0).report().handlerName());
    }

    @Test
    void whoeverGetsAReportHandlesItAndIsTold() {
        List<HandedOver> told = new ArrayList<>();
        service.onHandedOver(told::add);
        Report report = file(TARGET);
        UUID alex = UUID.randomUUID();

        Report given = assertInstanceOf(UpdateResult.Updated.class, service.assign(report.id(), alex, "Alex", STAFF, "Mod").join()).report();

        assertEquals(alex, given.handlerId());
        assertEquals(ReportStatus.CLAIMED, given.status());
        assertEquals(List.of(new HandedOver(given, null, STAFF, "Mod")), told);
    }

    /** Otherwise a friend could give a helper the report about themselves - or they could pass it on to a friend. */
    @Test
    void nobodyIsGivenOrPassesOnAReportAboutThemselves() {
        Report report = file(STAFF);
        UUID alex = UUID.randomUUID();

        assertInstanceOf(UpdateResult.AboutReceiver.class, service.assign(report.id(), STAFF, "Mod", alex, "Alex").join());
        assertInstanceOf(UpdateResult.AboutThemselves.class, service.assign(report.id(), alex, "Alex", STAFF, "Mod").join());
        assertEquals(ReportStatus.OPEN, service.find(report.id()).join().orElseThrow().status());
    }

    @Test
    void onlyWhoeverTookAReportPutsItBack() {
        Report report = file(TARGET);
        assertInstanceOf(UpdateResult.NotTheirs.class, service.release(report.id(), STAFF).join());
        service.claim(report.id(), STAFF, "Mod").join();
        assertInstanceOf(UpdateResult.NotTheirs.class, service.release(report.id(), UUID.randomUUID()).join());

        Report released = assertInstanceOf(UpdateResult.Updated.class, service.release(report.id(), STAFF).join()).report();

        assertEquals(ReportStatus.OPEN, released.status());
        assertNull(released.handlerId());
        assertNull(released.handlerName());
    }

    private Report file(UUID target) {
        return ((CreateResult.Created) service.create(draft(REPORTER, target), Duration.ZERO, 0).join()).report();
    }

    @Test
    void unknownReportsAreReportedAsNotFound() {
        assertInstanceOf(UpdateResult.NotFound.class, service.claim(999, STAFF, "Mod").join());
    }

    private Report draft(UUID reporter, UUID target) {
        return Report.open(reporter, "Reporter", target, "Target", "griefing", "world", 1.0, 64.0, 1.0, null, clock.instant());
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** In-memory {@link ReportRepository} - see docs/development/testing.md for why a fake, not a mock. */
    private static final class FakeReportRepository implements ReportRepository {
        private final Map<Long, Report> reports = new ConcurrentHashMap<>();
        private final AtomicLong ids = new AtomicLong();
        /** Runs once, right after the next read. */
        private Runnable afterRead;
        /** The answer of the database to the open-report count, instead of the real one. */
        private CompletableFuture<Integer> openCount;

        @Override
        public CompletableFuture<Optional<Report>> findById(Long id) {
            Optional<Report> found = Optional.ofNullable(reports.get(id));
            if (afterRead != null) {
                Runnable once = afterRead;
                afterRead = null;
                once.run();
            }
            return CompletableFuture.completedFuture(found);
        }

        @Override
        public CompletableFuture<Boolean> updateIfOpen(Report report) {
            boolean open = reports.containsKey(report.id()) && reports.get(report.id()).status().isOpen();
            if (open) {
                reports.put(report.id(), report);
            }
            return CompletableFuture.completedFuture(open);
        }

        @Override
        public CompletableFuture<List<Report>> findAll() {
            return CompletableFuture.completedFuture(sorted(reports.values().stream().toList()));
        }

        @Override
        public CompletableFuture<Report> save(Report report) {
            Report saved = report.id() == 0 ? report.withId(ids.incrementAndGet()) : report;
            reports.put(saved.id(), saved);
            return CompletableFuture.completedFuture(saved);
        }

        @Override
        public CompletableFuture<Void> deleteById(Long id) {
            reports.remove(id);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<List<Report>> findByStatus(Set<ReportStatus> statuses, int limit) {
            return CompletableFuture.completedFuture(sorted(reports.values().stream()
                    .filter(report -> statuses.contains(report.status())).limit(limit).toList()));
        }

        @Override
        public CompletableFuture<List<Report>> findWaiting(int limit) {
            return CompletableFuture.completedFuture(reports.values().stream().filter(report -> report.status().isOpen())
                    .sorted(Comparator.comparing(Report::createdAt)).limit(limit).toList());
        }

        @Override
        public CompletableFuture<List<Report>> findByTarget(UUID targetId, int limit) {
            return CompletableFuture.completedFuture(sorted(reports.values().stream()
                    .filter(report -> report.targetId().equals(targetId)).limit(limit).toList()));
        }

        @Override
        public CompletableFuture<Integer> countOpenByReporter(UUID reporterId) {
            if (openCount != null) {
                return openCount;
            }
            return CompletableFuture.completedFuture((int) reports.values().stream()
                    .filter(report -> report.reporterId().equals(reporterId) && report.status().isOpen()).count());
        }

        @Override
        public CompletableFuture<Integer> countByStatus(Set<ReportStatus> statuses) {
            return CompletableFuture.completedFuture((int) reports.values().stream()
                    .filter(report -> statuses.contains(report.status())).count());
        }

        @Override
        public CompletableFuture<Map<ReportStatus, Integer>> countsAbout(UUID targetId) {
            return counts(report -> report.targetId().equals(targetId));
        }

        @Override
        public CompletableFuture<Map<ReportStatus, Integer>> countsBy(UUID reporterId) {
            return counts(report -> report.reporterId().equals(reporterId));
        }

        private CompletableFuture<Map<ReportStatus, Integer>> counts(Predicate<Report> which) {
            return CompletableFuture.completedFuture(reports.values().stream().filter(which)
                    .collect(Collectors.toMap(Report::status, report -> 1, Integer::sum)));
        }

        private static List<Report> sorted(List<Report> list) {
            List<Report> copy = new ArrayList<>(list);
            copy.sort(Comparator.comparing(Report::createdAt).reversed());
            return copy;
        }
    }
}
