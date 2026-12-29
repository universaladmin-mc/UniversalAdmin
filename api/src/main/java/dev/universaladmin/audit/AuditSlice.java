package dev.universaladmin.audit;

import java.util.List;

/**
 * One page of the audit log read from the newest entry on, see
 * {@link AuditService#newest}. Unlike {@link AuditPage} it does not say how
 * many entries there are: counting them reads the whole log.
 *
 * @param items newest first
 * @param more  whether there are older ones that match, too
 * @since 2.5
 */
public record AuditSlice(List<AuditEvent> items, boolean more) {

    public AuditSlice {
        items = List.copyOf(items);
    }

    /** The id to ask for the next page with; {@code null} if there is nothing on this one. */
    public Long oldestId() {
        return items.isEmpty() ? null : items.getLast().id();
    }
}
