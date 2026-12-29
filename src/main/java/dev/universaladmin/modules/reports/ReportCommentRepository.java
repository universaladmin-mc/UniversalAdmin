package dev.universaladmin.modules.reports;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Persistence for {@link ReportComment}s. */
public interface ReportCommentRepository {

    CompletableFuture<Void> add(ReportComment comment);

    /** Every comment on the report, the first one first. */
    CompletableFuture<List<ReportComment>> of(long reportId);
}
