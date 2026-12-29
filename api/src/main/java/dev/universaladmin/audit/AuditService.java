package dev.universaladmin.audit;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Application-level entry point for audit logging. {@link dev.universaladmin.action.ActionExecutor}
 * calls {@link #record} after a successful (or, if opted in, a failed)
 * action; nothing else writes to {@code AuditEventRepository} directly - see
 * docs/architecture/actions.md#audit-hook.
 */
public interface AuditService {

    /** Persists {@code entry}. Failure to write never propagates as a reason to fail the action that triggered it. */
    CompletableFuture<Void> record(AuditEvent entry);

    /** Filtered, paginated audit history - see {@link AuditQuery}. */
    CompletableFuture<AuditPage> query(AuditQuery query);

    /**
     * The audit log page by page from the newest entry on, however long it
     * is: the first {@link AuditQuery#pageSize()} entries that match, older
     * than the one with the id {@code beforeId} - {@code null} for the first
     * page, then {@link AuditSlice#oldestId()} of the page before. Entries
     * that are written in between do not move the pages.
     * {@link AuditQuery#page()} means nothing here. Only players have an
     * {@link AuditQuery#actorId()}, and a {@link AuditQuery#targetId()} that
     * is a UUID is taken for a player's.
     *
     * @since 2.5
     */
    default CompletableFuture<AuditSlice> newest(AuditQuery query, Long beforeId) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException("This audit log cannot be read page by page"));
    }

    /** Most recent events first, capped at {@code limit}, no filters - shorthand for a common {@link #query} shape. */
    CompletableFuture<List<AuditEvent>> recent(int limit);

    CompletableFuture<Optional<AuditEvent>> findById(Long id);

    /**
     * Deletes entries older than the configured {@code audit.retention-days}
     * setting; a no-op returning {@code 0} if retention is unlimited
     * ({@code 0} days) or disabled. Returns the number of entries deleted.
     * Called periodically by the Audit Log module, never on every server
     * tick - see docs/user/audit-log.md#retention.
     */
    CompletableFuture<Integer> cleanupExpired();

    /**
     * Observes every audit event - the one stream that describes everything
     * staff did, in one uniform shape, whichever module or frontend it came
     * from. Typical use: an extension mirroring punishments to Discord. Since
     * 2.0 that includes events that are not in the log, because the server
     * keeps none or storing failed; their {@link AuditEvent#id()} is
     * {@code null}. Listeners run off the main thread; one that throws never
     * affects the others or the action. Prefer
     * {@code ModuleContext#subscribeAudit}, which unsubscribes on disable.
     *
     * <p>To react to an action, not to describe it, use
     * {@code ModuleContext#subscribe}: it has the input and the result, and
     * also covers actions that are not audited.
     */
    default void subscribe(AuditListener listener) {
    }

    default void unsubscribe(AuditListener listener) {
    }
}
