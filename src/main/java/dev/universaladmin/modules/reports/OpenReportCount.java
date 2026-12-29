package dev.universaladmin.modules.reports;

import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionEventListener;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.modules.reports.action.ReportActionIds;
import dev.universaladmin.status.ReportOverview;
import java.util.Set;

/**
 * The number of open reports for scoreboards and placeholders, in memory.
 * Loaded again after every action that changes a report - the action and not
 * its audit entry, which there is none of with {@code audit.enabled: false} -
 * and every few seconds for the reports of other servers.
 */
final class OpenReportCount implements ReportOverview, ActionEventListener {

    private static final Set<ActionId> CHANGING =
            Set.of(ReportActionIds.CREATE, ReportActionIds.CLAIM, ReportActionIds.RESOLVE, ReportActionIds.REJECT);

    private final ReportService reports;
    private volatile int count;

    OpenReportCount(ReportService reports) {
        this.reports = reports;
    }

    @Override
    public int openReports() {
        return count;
    }

    void refresh() {
        reports.openCount().thenAccept(open -> count = open);
    }

    @Override
    public void onActionEvent(ActionEvent event) {
        if (event instanceof ActionEvent.Executed<?, ?> && CHANGING.contains(event.id())) {
            refresh();
        }
    }
}
