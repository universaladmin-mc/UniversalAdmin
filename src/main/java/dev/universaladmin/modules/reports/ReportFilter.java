package dev.universaladmin.modules.reports;

import java.util.List;
import java.util.UUID;

/** Which reports the list shows - all but the last are open ones. */
public enum ReportFilter {
    OPEN,
    MINE,
    /** Nobody handles it yet. */
    FREE,
    ALL;

    public boolean matches(Report report, UUID viewer) {
        return switch (this) {
            case OPEN -> report.status().isOpen();
            case MINE -> report.status().isOpen() && viewer.equals(report.handlerId());
            case FREE -> report.status() == ReportStatus.OPEN;
            case ALL -> true;
        };
    }

    /** @param waiting the open reports, see {@link ReportService#waiting} */
    public List<Report> of(List<Report> waiting, UUID viewer) {
        return waiting.stream().filter(report -> matches(report, viewer)).toList();
    }
}
