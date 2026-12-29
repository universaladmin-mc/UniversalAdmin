package dev.universaladmin.audit;

/** Receives every {@link AuditEvent} - see {@link AuditService#subscribe}. */
@FunctionalInterface
public interface AuditListener {

    /**
     * Called off the main thread, once per event, after the attempt to store
     * it. {@link AuditEvent#id()} is {@code null} if it is not in the log:
     * the server keeps none ({@code audit.enabled: false}), or storing failed.
     */
    void onAuditEvent(AuditEvent event);
}
