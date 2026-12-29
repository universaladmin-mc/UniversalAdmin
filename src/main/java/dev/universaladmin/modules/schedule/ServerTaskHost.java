package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import java.time.Duration;
import java.time.LocalTime;
import java.util.concurrent.CompletableFuture;

/** Actions of a task run as UniversalAdmin itself, so their checks and audit entries are the same as when staff does it. */
final class ServerTaskHost implements TaskHost {

    private final ActionExecutor actions;
    private final NotificationService notifications;
    private final MessageService messages;
    private final ScheduleTexts texts;

    ServerTaskHost(ActionExecutor actions, NotificationService notifications, MessageService messages, ScheduleTexts texts) {
        this.actions = actions;
        this.notifications = notifications;
        this.messages = messages;
        this.texts = texts;
    }

    /** The name is what the audit log and the maintenance menu show as "by". */
    static ActionContext systemContext() {
        return new ActionContext(Actor.system("UniversalAdmin"), Source.SYSTEM);
    }

    @Override
    public <I, R> CompletableFuture<ActionResult<R>> run(ActionId action, I input) {
        return actions.execute(action, systemContext(), input);
    }

    @Override
    public void tellStaff(ScheduledTask task, LocalTime at, Duration remaining) {
        notifications.notifyStaff(SchedulePermissions.MANAGE, Notification.localized(() -> messages.get(
                MessageKey.of("schedule.notify"), task.name(), texts.kind(task.kind()), at.toString(),
                texts.duration(remaining), String.valueOf(task.id()))));
    }
}
