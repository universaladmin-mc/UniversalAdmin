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
import java.util.function.Consumer;
import java.util.function.Function;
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

        /** The report is about the one it was to be given to. */
        record AboutReceiver(Report report) implements UpdateResult {
        }

        /** Only the one who took a report can put it back. */
        record NotTheirs(Report report) implements UpdateResult {
        }
    }

    /**
     * A report changed hands without the one it concerns doing it: taken over
     * by somebody, or given to somebody.
     *
     * @param report with its new handler
     * @param from   who handled it before, {@code null} if nobody
     * @param byId   who did this, {@code null} for the console
     */
    public record HandedOver(Report report, UUID from, UUID byId, String byName) {
    }

    private static final Set<ReportStatus> OPEN = EnumSet.of(ReportStatus.OPEN, ReportStatus.CLAIMED);

    private final ReportRepository repository;
    private final Clock clock;
    private final Predicate<UUID> topStaff;
    private final Map<UUID, Instant> lastReportAt = new ConcurrentHashMap<>();
    private volatile Consumer<HandedOver> onHandedOver = change -> { };

    /** @param topStaff whether nobody is above a player on this server - they handle a report about themselves, too */
    public ReportService(ReportRepository repository, Clock clock, Predicate<UUID> topStaff) {
        this.repository = repository;
        this.clock = clock;
        this.topStaff = topStaff;
    }

    /** Called whenever a report was taken over or given to somebody, from any thread. */
    public void onHandedOver(Consumer<HandedOver> listener) {
        this.onHandedOver = listener;
    }

    /**
     * Whether {@code report} is about {@code staffId} and therefore for
     * somebody else to handle: taking, resolving and rejecting it is refused,
     * and so is what the team wrote about it. Looking at the report itself is
     * not. Whoever has nobody above them is excepted.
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
        return ifOpen(id, staffId, report -> handOver(report, staffId, staffName, staffId, staffName));
    }

    /** Gives an open report to {@code staffId}, whether or not somebody handles it already. */
    public CompletableFuture<UpdateResult> assign(long id, UUID staffId, String staffName, UUID byId, String byName) {
        return ifOpen(id, byId, report -> isTheirOwn(report, staffId)
                ? CompletableFuture.completedFuture(new UpdateResult.AboutReceiver(report))
                : handOver(report, staffId, staffName, byId, byName));
    }

    /** Puts a report back that {@code staffId} has taken. */
    public CompletableFuture<UpdateResult> release(long id, UUID staffId) {
        return ifOpen(id, null, report -> report.handlerId() == null || !report.handlerId().equals(staffId)
                ? CompletableFuture.completedFuture(new UpdateResult.NotTheirs(report))
                : store(report.release(clock.instant())));
    }

    private CompletableFuture<UpdateResult> handOver(Report report, UUID toId, String toName, UUID byId, String byName) {
        return store(report.claim(toId, toName, clock.instant())).thenApply(result -> {
            boolean concernsSomebodyElse = report.handlerId() != null && !report.handlerId().equals(byId) || toId != null && !toId.equals(byId);
            if (result instanceof UpdateResult.Updated updated && concernsSomebodyElse) {
                onHandedOver.accept(new HandedOver(updated.report(), report.handlerId(), byId, byName));
            }
            return result;
        });
    }

    /** @param by whose own report it must not be, {@code null} to leave that out */
    private CompletableFuture<UpdateResult> ifOpen(long id, UUID by, Function<Report, CompletableFuture<UpdateResult>> change) {
        return repository.findById(id).thenCompose(found -> {
            if (found.isEmpty()) {
                return CompletableFuture.completedFuture(new UpdateResult.NotFound());
            }
            Report report = found.get();
            if (!report.status().isOpen()) {
                return CompletableFuture.completedFuture(new UpdateResult.AlreadyClosed(report));
            }
            if (isTheirOwn(report, by)) {
                return CompletableFuture.completedFuture(new UpdateResult.AboutThemselves(report));
            }
            return change.apply(report);
        });
    }

    /** Resolves or rejects an open report with an optional staff note. */
    public CompletableFuture<UpdateResult> close(long id, ReportStatus status, UUID staffId, String staffName, String note) {
        return ifOpen(id, staffId, report -> store(report.close(status, staffId, staffName, note, clock.instant())));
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

    /** The open reports in the order they are worked through: whoever waits longest first. */
    public CompletableFuture<List<Report>> waiting(int limit) {
        return repository.findWaiting(limit);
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
