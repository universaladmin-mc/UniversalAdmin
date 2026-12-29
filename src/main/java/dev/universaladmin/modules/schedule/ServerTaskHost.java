package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Actions of a task run as UniversalAdmin itself, so their checks and audit entries are the same as when staff does it. */
final class ServerTaskHost implements TaskHost, NetworkListener {

    /** Tells staff on the other servers of a network that a task failed here. */
    static final String FAILED_TOPIC = "core.schedule.failed";

    private final ActionExecutor actions;
    private final NotificationService notifications;
    private final MessageService messages;
    private final NetworkService network;
    private final TaskRules rules;
    private final ScheduleTexts texts;

    ServerTaskHost(ActionExecutor actions, NotificationService notifications, MessageService messages, NetworkService network,
            TaskRules rules, ScheduleTexts texts) {
        this.actions = actions;
        this.notifications = notifications;
        this.messages = messages;
        this.network = network;
        this.rules = rules;
        this.texts = texts;
    }

    /**
     * The name is what the audit log and the maintenance menu show as "by".
     * Not {@link Actor#system}: somebody planned it, and what they may not do
     * to a colleague of a higher rank, the task of an extension must not do
     * for them.
     */
    static ActionContext automaticContext() {
        return new ActionContext(Actor.automatic("UniversalAdmin"), Source.SYSTEM);
    }

    @Override
    public <I, R> CompletableFuture<ActionResult<R>> run(ActionId action, I input) {
        return actions.execute(action, automaticContext(), input);
    }

    /**
     * Everyone gets the buttons they may use: postponing a restart takes the
     * permission for it, skipping it does not - and both take one more if
     * the task runs on other servers as well.
     */
    @Override
    public void tellStaff(ScheduledTask task, Instant run, LocalTime at, Duration remaining) {
        Optional<TaskKind> kind = rules.kind(task.kind());
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.hasPermission(SchedulePermissions.MANAGE.value())) {
                continue;
            }
            Predicate<PermissionNode> permissions = node -> player.hasPermission(node.value());
            boolean maySkip = rules.checkServer(task.server(), permissions).isEmpty();
            boolean mayPostpone = kind.isPresent()
                    && rules.checkPermissions(kind.get(), task.options(), task.server(), permissions).isEmpty();
            notifications.notifyPlayer(player.getUniqueId(), Notification.localized(() -> {
                String id = String.valueOf(task.id());
                String seen = String.valueOf(run.getEpochSecond());
                String text = messages.get(MessageKey.of("schedule.notify"), task.name(), texts.kind(task.kind()), at.toString(),
                        texts.duration(remaining));
                return text + (maySkip ? messages.get(MessageKey.of("schedule.notify-skip"), id, seen) : "")
                        + (mayPostpone ? messages.get(MessageKey.of("schedule.notify-postpone"), id, seen) : "");
            }));
        }
    }

    @Override
    public void tellFailure(ScheduledTask task, TaskOutcome outcome) {
        notifications.notifyStaff(SchedulePermissions.MANAGE, Notification.localized(() -> failed(task.name(), outcome)
                + messages.get(MessageKey.of("schedule.failed-show"), String.valueOf(task.id()))));
        if (network.enabled()) {
            network.publish(FAILED_TOPIC, Map.of("task", task.name(), "outcome", Outcomes.encode(outcome)));
        }
    }

    /** A task failed on another server. */
    @Override
    public void onMessage(NetworkMessage message) {
        Outcomes.decode(TaskOutcome.Status.FAILED.id(), message.get("outcome", "")).ifPresent(outcome ->
                notifications.notifyStaff(SchedulePermissions.MANAGE, Notification.localized(() ->
                        messages.get(MessageKey.of("schedule.from-server"), message.source()) + failed(message.get("task", "?"), outcome))));
    }

    private String failed(String task, TaskOutcome outcome) {
        return messages.get(MessageKey.of("schedule.failed"), task, texts.result(outcome));
    }
}
