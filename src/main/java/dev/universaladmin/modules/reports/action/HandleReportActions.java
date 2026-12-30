package dev.universaladmin.modules.reports.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportComment;
import dev.universaladmin.modules.reports.ReportCommentRepository;
import dev.universaladmin.modules.reports.ReportService.UpdateResult;
import dev.universaladmin.modules.reports.ReportService;
import dev.universaladmin.modules.reports.ReportsPermissions;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** What happens to a report between taking and closing it: putting it back, giving it to somebody, a comment. */
public final class HandleReportActions {

    /** Longest comment accepted; longer input is rejected rather than silently cut. */
    public static final int MAX_COMMENT = 512;

    private HandleReportActions() {
    }

    /** @param receiver a staff member who is on this server */
    public record AssignInput(long reportId, PlayerRef receiver) {
    }

    public record CommentInput(long reportId, String text) {
    }

    /** Puts a report back that one has taken oneself. */
    public static final class Release implements Action<Long, Report> {

        private final ReportService reports;

        public Release(ReportService reports) {
            this.reports = reports;
        }

        @Override
        public ActionId id() {
            return ReportActionIds.RELEASE;
        }

        @Override
        public CompletableFuture<ActionResult<Report>> execute(ActionContext context, Long reportId) {
            return reports.release(reportId, context.actor().playerId())
                    .thenApply(result -> result(context, result, reportId, "reports.released"));
        }
    }

    /** Gives a report to somebody else on the team - only to somebody who may handle it and is there to hear of it. */
    public static final class Assign implements Action<AssignInput, Report> {

        private final ReportService reports;
        private final TaskScheduler scheduler;

        public Assign(ReportService reports, TaskScheduler scheduler) {
            this.reports = reports;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return ReportActionIds.ASSIGN;
        }

        @Override
        public CompletableFuture<ActionResult<Report>> execute(ActionContext context, AssignInput input) {
            PlayerRef receiver = input.receiver();
            return scheduler.supplyOnMainThread(() -> {
                Player player = context.hides(receiver.id()) ? null : Bukkit.getPlayer(receiver.id());
                return player != null && player.hasPermission(ReportsPermissions.MANAGE.value());
            }).thenCompose(mayHandleIt -> mayHandleIt
                    ? reports.assign(input.reportId(), receiver.id(), PlayerNames.real(receiver.id(), receiver.name()), context.actor().playerId(), context.actor().displayName())
                            .thenApply(result -> result(context, result, input.reportId(), "reports.assigned"))
                    : CompletableFuture.completedFuture(ActionResult.<Report>failure(
                            FailureReason.VALIDATION, MessageKey.of("reports.action.cannot-receive"), receiver.name())));
        }
    }

    /** Writes something down for whoever goes on with the report. */
    public static final class Comment implements Action<CommentInput, Void> {

        private final ReportService reports;
        private final ReportCommentRepository comments;

        public Comment(ReportService reports, ReportCommentRepository comments) {
            this.reports = reports;
            this.comments = comments;
        }

        @Override
        public ActionId id() {
            return ReportActionIds.COMMENT;
        }

        @Override
        public CompletableFuture<ActionResult<Void>> execute(ActionContext context, CommentInput input) {
            return reports.find(input.reportId()).thenCompose(found -> {
                String id = Long.toString(input.reportId());
                if (found.isEmpty()) {
                    return CompletableFuture.completedFuture(ActionResult.<Void>failure(
                            FailureReason.NOT_FOUND, MessageKey.of("reports.action.not-found"), id));
                }
                if (reports.isTheirOwn(found.get(), context.actor().playerId())) {
                    // They do not see the comments either.
                    return CompletableFuture.completedFuture(ActionResult.<Void>failure(
                            FailureReason.NOT_PERMITTED, MessageKey.of("reports.action.about-yourself"), id));
                }
                return comments.add(new ReportComment(0, input.reportId(), context.actor().playerId(), context.actor().displayName(),
                                input.text().trim(), Instant.now()))
                        .thenApply(ignored -> ActionResult.success(null, MessageKey.of("reports.commented"), id));
            });
        }
    }

    private static ActionResult<Report> result(ActionContext context, UpdateResult result, long reportId, String success) {
        String id = Long.toString(reportId);
        return switch (result) {
            case UpdateResult.Updated updated -> ActionResult.success(updated.report(), MessageKey.of(success), id,
                    context.nameFor(updated.report().targetId(), updated.report().targetName()),
                    updated.report().handlerName() == null ? "-" : context.nameFor(updated.report().handlerId(), updated.report().handlerName()));
            case UpdateResult.NotFound notFound -> ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("reports.action.not-found"), id);
            case UpdateResult.AlreadyClosed closed -> ActionResult.failure(
                    FailureReason.CONFLICT, MessageKey.of("reports.action.already-closed"), id);
            case UpdateResult.AboutThemselves own -> ActionResult.failure(
                    FailureReason.NOT_PERMITTED, MessageKey.of("reports.action.about-yourself"), id);
            case UpdateResult.AboutReceiver receiver -> ActionResult.failure(
                    FailureReason.VALIDATION, MessageKey.of("reports.action.about-receiver"),
                    context.nameFor(receiver.report().targetId(), receiver.report().targetName()));
            case UpdateResult.NotTheirs other -> ActionResult.failure(
                    FailureReason.CONFLICT, MessageKey.of("reports.action.not-yours"), id);
        };
    }
}
