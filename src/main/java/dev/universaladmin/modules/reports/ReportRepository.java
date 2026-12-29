package dev.universaladmin.modules.reports;

import dev.universaladmin.storage.Repository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Persistence for {@link Report}s - see {@code JdbcReportRepository}. Newest first, except {@link #findWaiting}. */
public interface ReportRepository extends Repository<Report, Long> {

    CompletableFuture<List<Report>> findByStatus(Set<ReportStatus> statuses, int limit);

    /** The open reports, whoever waits longest first. */
    CompletableFuture<List<Report>> findWaiting(int limit);

    CompletableFuture<List<Report>> findByTarget(UUID targetId, int limit);

    /** How many reports filed by {@code reporterId} are still open - for the per-player limit. */
    CompletableFuture<Integer> countOpenByReporter(UUID reporterId);

    /** Stores the changed {@code report} if it is still open in the database; {@code false} if someone else closed it first. */
    CompletableFuture<Boolean> updateIfOpen(Report report);

    CompletableFuture<Integer> countByStatus(Set<ReportStatus> statuses);

    /** How many reports there are about {@code targetId}; a status without any is missing. */
    CompletableFuture<Map<ReportStatus, Integer>> countsAbout(UUID targetId);

    /** How many reports {@code reporterId} has filed; a status without any is missing. */
    CompletableFuture<Map<ReportStatus, Integer>> countsBy(UUID reporterId);
}
