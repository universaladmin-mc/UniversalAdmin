package dev.universaladmin.modules.reports;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.reports.ReportService.HandedOver;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.command.CommandSender;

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
            if (report.handlerId() == null) {
                tell(change.from(), "reports.notify.taken-over", report, change.byId(), change.byName());
            } else {
                tell(change.from(), "reports.notify.taken-over", report, report.handlerId(), report.handlerName());
            }
        }
        if (report.handlerId() != null && !report.handlerId().equals(change.byId())) {
            tell(report.handlerId(), "reports.notify.given", report, change.byId(), change.byName());
        }
    }

    public void onNetworkMessage(NetworkMessage message) {
        notify(UUID.fromString(message.get("to", "")), message.get("text", ""), message.get("id", "?"),
                ReportNames.in(message, "target"), ReportNames.in(message, "by"));
    }

    /** @param byId {@code null} for the console */
    private void tell(UUID staffId, String key, Report report, UUID byId, String by) {
        String id = Long.toString(report.id());
        notify(staffId, key, id, reader -> ReportNames.target(report, reader),
                byId == null ? reader -> by : reader -> PlayerNames.shownTo(reader, byId, by));
        network.publish(NETWORK_TOPIC, Map.of("to", staffId.toString(), "text", key, "id", id,
                "target", report.targetName(), "target-id", report.targetId().toString(),
                "by", by, "by-id", byId == null ? "" : byId.toString()));
    }

    private void notify(UUID staffId, String key, String id, Function<CommandSender, String> target, Function<CommandSender, String> by) {
        Notification notice = Notification.personal(reader -> messages.get(MessageKey.of(key), id, target.apply(reader), by.apply(reader)));
        scheduler.runOnMainThread(() -> notifications.notifyPlayer(staffId, notice));
    }
}
