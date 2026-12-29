package dev.universaladmin.modules.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.modules.reports.action.ReportActionIds;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** The open-report count of displays follows the actions, with or without an audit log. */
class OpenReportCountTest {

    private final ReportService reports = mock(ReportService.class);
    private final OpenReportCount count = new OpenReportCount(reports);

    private void open(int reportsOpen) {
        when(reports.openCount()).thenReturn(CompletableFuture.completedFuture(reportsOpen));
    }

    private void executed(ActionId id) {
        count.onActionEvent(new ActionEvent.Executed<>(id, mock(ActionContext.class), null, new ActionResult.Success<>(null, Map.of())));
    }

    @Test
    void everyActionThatChangesAReportReloadsIt() {
        open(3);
        executed(ReportActionIds.CREATE);
        assertEquals(3, count.openReports());

        open(2);
        executed(ReportActionIds.RESOLVE);
        assertEquals(2, count.openReports());

        open(1);
        executed(ReportActionIds.REJECT);
        assertEquals(1, count.openReports());
    }

    @Test
    void otherActionsCostNoQuery() {
        open(5);

        executed(ActionId.core("players.heal"));
        executed(ReportActionIds.TELEPORT);

        assertEquals(0, count.openReports());
    }
}
