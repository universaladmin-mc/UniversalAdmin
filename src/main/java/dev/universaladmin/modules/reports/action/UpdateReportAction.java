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
import dev.universaladmin.modules.reports.ReporterNotices;
import dev.universaladmin.modules.reports.ReportsSettings;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;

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

    /** Enough of the reason to recognise the report by, on one or two lines of chat. */
    private static final int QUOTED_LENGTH = 60;

    private final Kind kind;
    private final ReportService reports;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final NetworkService network;
    private final ReporterNotices notices;

    public UpdateReportAction(
            Kind kind, ReportService reports, SettingsService settings, NotificationService notifications,
            MessageService messages, TaskScheduler scheduler, NetworkService network, ReporterNotices notices) {
        this.kind = kind;
        this.reports = reports;
        this.settings = settings;
        this.notifications = notifications;
        this.messages = messages;
        this.scheduler = scheduler;
        this.network = network;
        this.notices = notices;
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
                    String about = quoted(report);
                    notices.closed(report);
                    notifyReporter(report.id(), report.reporterId(), about, report.status() == ReportStatus.RESOLVED, report.updatedAt());
                    // "target" from when it was the name: servers before 2.4 put it into the same message.
                    network.publish(NETWORK_TOPIC, Map.of("id", Long.toString(report.id()), "reporter", report.reporterId().toString(),
                            "target", about, "resolved", Boolean.toString(report.status() == ReportStatus.RESOLVED),
                            "closed-at", Long.toString(report.updatedAt().toEpochMilli())));
                }
                yield ActionResult.success(updated.report(), MessageKey.of(switch (kind) {
                    case CLAIM -> "reports.claimed";
                    case RESOLVE -> "reports.resolved";
                    case REJECT -> "reports.rejected";
                }), Long.toString(updated.report().id()),
                        context.nameFor(updated.report().targetId(), updated.report().targetName()));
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
        // Without a number from a server before 2.5: then the reporter may hear it once more when they join the next time.
        notifyReporter(Long.parseLong(message.get("id", "0")), UUID.fromString(message.get("reporter", "")), message.get("target", "?"),
                Boolean.parseBoolean(message.get("resolved", "false")), Instant.ofEpochMilli(Long.parseLong(message.get("closed-at", "0"))));
    }

    /**
     * What the reporter wrote, for them to know which report it is - not the
     * reported player's name: that is the real one, and whoever reported a
     * nick must not learn who is behind it.
     */
    public static String quoted(Report report) {
        String reason = report.reason();
        return reason.codePointCount(0, reason.length()) <= QUOTED_LENGTH
                ? reason : reason.substring(0, reason.offsetByCodePoints(0, QUOTED_LENGTH)).stripTrailing() + "...";
    }

    private void notifyReporter(long reportId, UUID reporterId, String about, boolean resolved, Instant closedAt) {
        if (!settings.get(ReportsSettings.NOTIFY_REPORTER)) {
            return;
        }
        String key = resolved ? "reports.notify.reporter-resolved" : "reports.notify.reporter-rejected";
        Notification notice = Notification.localized(() -> messages.get(MessageKey.of(key), about));
        scheduler.runOnMainThread(() -> {
            notifications.notifyPlayer(reporterId, notice);
            if (reportId != 0 && Bukkit.getPlayer(reporterId) != null) {
                notices.told(reportId, reporterId, closedAt);
            }
        });
    }
}
