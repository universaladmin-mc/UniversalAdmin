package dev.universaladmin.modules.reports;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Business rules for player reports: who may file one (not about yourself,
 * not faster than the cooldown, not more than the open-report limit), and
 * the claim → resolve/reject lifecycle. Shared by the actions behind
 * {@code /report}, {@code /admin reports} and the reports GUI.
 *
 * <p>The per-player cooldown is kept in memory on purpose - it is spam
 * protection, not history, and resetting it on restart is harmless.
 */
public final class ReportService {

    /** Why a report was not accepted. */
    public enum Rejection {
        SELF,
        COOLDOWN,
        TOO_MANY_OPEN
    }

    /** Outcome of {@link #create}. */
    public sealed interface CreateResult {
        record Created(Report report) implements CreateResult {
        }

        record Rejected(Rejection reason, Duration retryAfter) implements CreateResult {
        }
    }

    /** Outcome of {@link #claim}/{@link #close}. */
    public sealed interface UpdateResult {
        record Updated(Report report) implements UpdateResult {
        }

        record NotFound() implements UpdateResult {
        }

        record AlreadyClosed(Report report) implements UpdateResult {
        }

        /** The report is about the one who wants to handle it, see {@link #isTheirOwn}. */
        record AboutThemselves(Report report) implements UpdateResult {
        }
    }

    private static final Set<ReportStatus> OPEN = EnumSet.of(ReportStatus.OPEN, ReportStatus.CLAIMED);

    private final ReportRepository repository;
    private final Clock clock;
    private final Predicate<UUID> topStaff;
    private final Map<UUID, Instant> lastReportAt = new ConcurrentHashMap<>();

    /** @param topStaff whether nobody is above a player on this server - they handle a report about themselves, too */
    public ReportService(ReportRepository repository, Clock clock, Predicate<UUID> topStaff) {
        this.repository = repository;
        this.clock = clock;
        this.topStaff = topStaff;
    }

    /**
     * Whether {@code report} is about {@code staffId} and therefore for
     * somebody else to handle: taking, resolving and rejecting it is refused,
     * looking at it is not. Whoever has nobody above them is excepted.
     */
    public boolean isTheirOwn(Report report, UUID staffId) {
        return report.targetId().equals(staffId) && !topStaff.test(staffId);
    }

    /**
     * Files {@code draft} unless a rule forbids it. The cooldown starts only
     * for an accepted report.
     *
     * @param cooldown minimum time between two reports by the same player; zero disables it
     * @param maxOpen  maximum open reports per reporter; zero or less disables the limit
     */
    public CompletableFuture<CreateResult> create(Report draft, Duration cooldown, int maxOpen) {
        if (draft.reporterId().equals(draft.targetId())) {
            return CompletableFuture.completedFuture(new CreateResult.Rejected(Rejection.SELF, Duration.ZERO));
        }
        Instant now = clock.instant();
        Duration wait = startCooldown(draft.reporterId(), now, cooldown);
        if (wait.isPositive()) {
            return CompletableFuture.completedFuture(new CreateResult.Rejected(Rejection.COOLDOWN, wait));
        }
        CompletableFuture<Integer> openCount = maxOpen > 0
                ? repository.countOpenByReporter(draft.reporterId())
                : CompletableFuture.completedFuture(0);
        return openCount.thenCompose(open -> {
            if (maxOpen > 0 && open >= maxOpen) {
                return CompletableFuture.<CreateResult>completedFuture(new CreateResult.Rejected(Rejection.TOO_MANY_OPEN, Duration.ZERO));
            }
            return repository.save(draft).<CreateResult>thenApply(CreateResult.Created::new);
        }).whenComplete((result, error) -> {
            if (error != null || result instanceof CreateResult.Rejected) {
                lastReportAt.remove(draft.reporterId(), now);
            }
        });
    }

    /**
     * Starts the cooldown, or says how much of the last one is left. Before
     * the database is asked, so that two reports at the same moment do not
     * both find it over; {@link #create} takes it back if nothing was filed.
     */
    private Duration startCooldown(UUID reporterId, Instant now, Duration cooldown) {
        AtomicReference<Duration> wait = new AtomicReference<>(Duration.ZERO);
        lastReportAt.compute(reporterId, (id, last) -> {
            Duration left = last == null ? Duration.ZERO : cooldown.minus(Duration.between(last, now));
            if (left.isPositive()) {
                wait.set(left);
                return last;
            }
            return now;
        });
        return wait.get();
    }

    /** Marks an open report as being handled by a staff member. Re-claiming a claimed report hands it over. */
    public CompletableFuture<UpdateResult> claim(long id, UUID staffId, String staffName) {
        return repository.findById(id).thenCompose(found -> {
            if (found.isEmpty()) {
                return CompletableFuture.<UpdateResult>completedFuture(new UpdateResult.NotFound());
            }
            Report report = found.get();
            if (!report.status().isOpen()) {
                return CompletableFuture.<UpdateResult>completedFuture(new UpdateResult.AlreadyClosed(report));
            }
            if (isTheirOwn(report, staffId)) {
                return CompletableFuture.<UpdateResult>completedFuture(new UpdateResult.AboutThemselves(report));
            }
            return store(report.claim(staffId, staffName, clock.instant()));
        });
    }

    /** Resolves or rejects an open report with an optional staff note. */
    public CompletableFuture<UpdateResult> close(long id, ReportStatus status, UUID staffId, String staffName, String note) {
        return repository.findById(id).thenCompose(found -> {
            if (found.isEmpty()) {
                return CompletableFuture.<UpdateResult>completedFuture(new UpdateResult.NotFound());
            }
            Report report = found.get();
            if (!report.status().isOpen()) {
                return CompletableFuture.<UpdateResult>completedFuture(new UpdateResult.AlreadyClosed(report));
            }
            if (isTheirOwn(report, staffId)) {
                return CompletableFuture.<UpdateResult>completedFuture(new UpdateResult.AboutThemselves(report));
            }
            return store(report.close(status, staffId, staffName, note, clock.instant()));
        });
    }

    /** Another staff member - here or on another server - may have closed it since it was read: theirs stands. */
    private CompletableFuture<UpdateResult> store(Report changed) {
        return repository.updateIfOpen(changed).thenCompose(stored -> stored
                ? CompletableFuture.<UpdateResult>completedFuture(new UpdateResult.Updated(changed))
                : repository.findById(changed.id()).thenApply(current -> current.isEmpty()
                        ? new UpdateResult.NotFound()
                        : new UpdateResult.AlreadyClosed(current.get())));
    }

    public CompletableFuture<Optional<Report>> find(long id) {
        return repository.findById(id);
    }

    public CompletableFuture<List<Report>> open(int limit) {
        return repository.findByStatus(OPEN, limit);
    }

    public CompletableFuture<List<Report>> recent(int limit) {
        return repository.findByStatus(EnumSet.allOf(ReportStatus.class), limit);
    }

    public CompletableFuture<List<Report>> about(UUID targetId, int limit) {
        return repository.findByTarget(targetId, limit);
    }

    /** The reports about {@code targetId}, in numbers. */
    public CompletableFuture<ReportTally> tallyAbout(UUID targetId) {
        return repository.countsAbout(targetId).thenApply(ReportTally::of);
    }

    /** The reports {@code reporterId} has filed, in numbers - how far to trust the next one. */
    public CompletableFuture<ReportTally> tallyBy(UUID reporterId) {
        return repository.countsBy(reporterId).thenApply(ReportTally::of);
    }

    public CompletableFuture<Integer> openCount() {
        return repository.countByStatus(OPEN);
    }
}
