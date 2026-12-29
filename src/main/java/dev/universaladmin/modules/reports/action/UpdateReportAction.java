package dev.universaladmin.modules.reports.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportService.UpdateResult;
import dev.universaladmin.modules.reports.ReportService;
import dev.universaladmin.modules.reports.ReportStatus;
import dev.universaladmin.modules.reports.ReportsSettings;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Claims, resolves or rejects a report - one action class, three registered ids. */
public final class UpdateReportAction implements Action<UpdateReportAction.Input, Report> {

    /** What the action does to the report. */
    public enum Kind {
        CLAIM(ReportActionIds.CLAIM),
        RESOLVE(ReportActionIds.RESOLVE),
        REJECT(ReportActionIds.REJECT);

        final ActionId id;

        Kind(ActionId id) {
            this.id = id;
        }
    }

    /** @param note optional staff note stored with a resolve/reject (ignored for a claim) */
    public record Input(long reportId, String note) {
    }

    /** The network channel a closed report is announced on - its reporter may be on another server. */
    public static final String NETWORK_TOPIC = "reports.closed";

    private final Kind kind;
    private final ReportService reports;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final NetworkService network;

    public UpdateReportAction(
            Kind kind, ReportService reports, SettingsService settings, NotificationService notifications,
            MessageService messages, TaskScheduler scheduler, NetworkService network) {
        this.kind = kind;
        this.reports = reports;
        this.settings = settings;
        this.notifications = notifications;
        this.messages = messages;
        this.scheduler = scheduler;
        this.network = network;
    }

    @Override
    public ActionId id() {
        return kind.id;
    }

    @Override
    public CompletableFuture<ActionResult<Report>> execute(ActionContext context, Input input) {
        String staffName = context.actor().displayName();
        String note = input.note() == null || input.note().isBlank() ? null : input.note().trim();
        CompletableFuture<UpdateResult> update = switch (kind) {
            case CLAIM -> reports.claim(input.reportId(), context.actor().playerId(), staffName);
            case RESOLVE -> reports.close(input.reportId(), ReportStatus.RESOLVED, context.actor().playerId(), staffName, note);
            case REJECT -> reports.close(input.reportId(), ReportStatus.REJECTED, context.actor().playerId(), staffName, note);
        };
        return update.thenApply(result -> switch (result) {
            case UpdateResult.Updated updated -> {
                if (kind != Kind.CLAIM) {
                    Report report = updated.report();
                    notifyReporter(report.reporterId(), report.targetName(), report.status() == ReportStatus.RESOLVED);
                    network.publish(NETWORK_TOPIC, Map.of("reporter", report.reporterId().toString(), "target", report.targetName(),
                            "resolved", Boolean.toString(report.status() == ReportStatus.RESOLVED)));
                }
                yield ActionResult.success(updated.report(), MessageKey.of(switch (kind) {
                    case CLAIM -> "reports.claimed";
                    case RESOLVE -> "reports.resolved";
                    case REJECT -> "reports.rejected";
                }), Long.toString(updated.report().id()), updated.report().targetName());
            }
            case UpdateResult.NotFound notFound -> ActionResult.failure(
                    FailureReason.NOT_FOUND, MessageKey.of("reports.action.not-found"), String.valueOf(input.reportId()));
            case UpdateResult.AlreadyClosed closed -> ActionResult.failure(
                    FailureReason.CONFLICT, MessageKey.of("reports.action.already-closed"), String.valueOf(input.reportId()));
            case UpdateResult.AboutThemselves own -> ActionResult.failure(
                    FailureReason.NOT_PERMITTED, MessageKey.of("reports.action.about-yourself"), String.valueOf(input.reportId()));
            case UpdateResult.AboutReceiver receiver -> throw new IllegalStateException("Nobody receives a report here");
            case UpdateResult.NotTheirs other -> throw new IllegalStateException("Anybody may do this to any report");
        });
    }

    /** A report was closed on another server of the network - tells the reporter if they are here. */
    public void onNetworkMessage(NetworkMessage message) {
        notifyReporter(UUID.fromString(message.get("reporter", "")), message.get("target", "?"),
                Boolean.parseBoolean(message.get("resolved", "false")));
    }

    private void notifyReporter(UUID reporterId, String targetName, boolean resolved) {
        if (!settings.get(ReportsSettings.NOTIFY_REPORTER)) {
            return;
        }
        String key = resolved ? "reports.notify.reporter-resolved" : "reports.notify.reporter-rejected";
        Notification notice = Notification.localized(() -> messages.get(MessageKey.of(key), targetName));
        scheduler.runOnMainThread(() -> notifications.notifyPlayer(reporterId, notice));
    }
}
