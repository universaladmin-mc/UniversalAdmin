package dev.universaladmin.modules.reports;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.reports.ReportService.HandedOver;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tells staff that a report changed hands without them: somebody took over
 * the one they were working on, or gave them one. In a network on every
 * server, they may be on another one.
 */
public final class HandlerNotices {

    /** The network channel a report that changed hands is announced on. */
    public static final String NETWORK_TOPIC = "reports.handed-over";

    private final NotificationService notifications;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final NetworkService network;

    public HandlerNotices(NotificationService notifications, MessageService messages, TaskScheduler scheduler, NetworkService network) {
        this.notifications = notifications;
        this.messages = messages;
        this.scheduler = scheduler;
        this.network = network;
    }

    public void handedOver(HandedOver change) {
        Report report = change.report();
        if (change.from() != null && !change.from().equals(change.byId()) && !change.from().equals(report.handlerId())) {
            tell(change.from(), "reports.notify.taken-over", report, Optional.ofNullable(report.handlerName()).orElse(change.byName()));
        }
        if (report.handlerId() != null && !report.handlerId().equals(change.byId())) {
            tell(report.handlerId(), "reports.notify.given", report, change.byName());
        }
    }

    public void onNetworkMessage(NetworkMessage message) {
        notify(UUID.fromString(message.get("to", "")), message.get("text", ""), message.get("id", "?"), message.get("target", "?"),
                message.get("by", "?"));
    }

    private void tell(UUID staffId, String key, Report report, String by) {
        String id = Long.toString(report.id());
        notify(staffId, key, id, report.targetName(), by);
        network.publish(NETWORK_TOPIC, Map.of("to", staffId.toString(), "text", key, "id", id, "target", report.targetName(), "by", by));
    }

    private void notify(UUID staffId, String key, String id, String target, String by) {
        Notification notice = Notification.localized(() -> messages.get(MessageKey.of(key), id, target, by));
        scheduler.runOnMainThread(() -> notifications.notifyPlayer(staffId, notice));
    }
}
