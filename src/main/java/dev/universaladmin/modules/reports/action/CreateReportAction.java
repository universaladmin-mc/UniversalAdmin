package dev.universaladmin.modules.reports.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportNames;
import dev.universaladmin.modules.reports.ReportService.CreateResult;
import dev.universaladmin.modules.reports.ReportService;
import dev.universaladmin.modules.reports.ReportsAlerts;
import dev.universaladmin.modules.reports.ReportsPermissions;
import dev.universaladmin.modules.reports.ReportsSettings;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Files a report ({@code /report}): records where the reporter stood, applies
 * the cooldown/open-report limits ({@link ReportService}), then notifies
 * every online staff member with {@link ReportsPermissions#VIEW} - with a
 * clickable "view" link and, if enabled, a sound.
 */
public final class CreateReportAction implements Action<CreateReportAction.Input, Report> {

    /**
     * @param targetId   the reported player
     * @param targetName their name, for display
     * @param reason     what the reporter wrote
     */
    public record Input(UUID targetId, String targetName, String reason) {
    }

    /** The network channel new reports are announced on to the staff of the other servers. */
    public static final String NETWORK_TOPIC = "reports.created";

    private final ReportService reports;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final NetworkService network;
    private final StaffAlerts alerts;

    public CreateReportAction(
            ReportService reports, SettingsService settings, NotificationService notifications,
            MessageService messages, TaskScheduler scheduler, NetworkService network, StaffAlerts alerts) {
        this.reports = reports;
        this.settings = settings;
        this.notifications = notifications;
        this.messages = messages;
        this.scheduler = scheduler;
        this.network = network;
        this.alerts = alerts;
    }

    @Override
    public ActionId id() {
        return ReportActionIds.CREATE;
    }

    @Override
    public CompletableFuture<ActionResult<Report>> execute(ActionContext context, Input input) {
        UUID reporterId = context.actor().playerId();
        if (reporterId == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(
                    FailureReason.VALIDATION, MessageKey.of("reports.action.players-only")));
        }
        boolean bypass = context.actor().hasPermission(ReportsPermissions.BYPASS_LIMITS);
        Duration cooldown = bypass ? Duration.ZERO : settings.get(ReportsSettings.COOLDOWN);
        int maxOpen = bypass ? 0 : settings.get(ReportsSettings.MAX_OPEN_PER_PLAYER);
        String reporterName = context.actor().displayName();

        return scheduler.supplyOnMainThread(() -> {
                    Player reporter = Bukkit.getPlayer(reporterId);
                    return reporter == null ? null : reporter.getLocation();
                })
                .thenCompose(location -> reports.create(draft(reporterId, reporterName, input, location), cooldown, maxOpen))
                .thenApply(result -> switch (result) {
                    case CreateResult.Created created -> {
                        Report report = created.report();
                        // The reporter sees the name they reported in every answer - the nick, if the target is nicked.
                        announce(reader -> ReportNames.reporter(report, reader),
                                reader -> reader instanceof Player player && player.getUniqueId().equals(reporterId)
                                        ? input.targetName() : ReportNames.target(report, reader),
                                report.reason(), report.id(), null);
                        network.publish(NETWORK_TOPIC, Map.of("id", Long.toString(report.id()), "reporter", report.reporterName(),
                                "reporter-id", report.reporterId().toString(), "target", report.targetName(),
                                "target-id", report.targetId().toString(), "reason", report.reason()));
                        yield ActionResult.success(created.report(), MessageKey.of("reports.filed"), input.targetName());
                    }
                    case CreateResult.Rejected rejected -> rejection(rejected);
                });
    }

    private Report draft(UUID reporterId, String reporterName, Input input, Location location) {
        return Report.open(reporterId, reporterName, input.targetId(), PlayerNames.real(input.targetId(), input.targetName()), input.reason().trim(),
                location == null || location.getWorld() == null ? null : location.getWorld().getName(),
                location == null ? null : location.getX(),
                location == null ? null : location.getY(),
                location == null ? null : location.getZ(),
                network.enabled() ? network.serverName() : null,
                Instant.now());
    }

    private ActionResult<Report> rejection(CreateResult.Rejected rejected) {
        return switch (rejected.reason()) {
            case SELF -> ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("reports.action.self"));
            case COOLDOWN -> ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("reports.action.cooldown"),
                    DurationParser.format(rejected.retryAfter().plusSeconds(1)));
            case TOO_MANY_OPEN -> ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("reports.action.too-many"),
                    settings.get(ReportsSettings.MAX_OPEN_PER_PLAYER));
        };
    }

    /** A report was filed on another server of the network. */
    public void onNetworkMessage(NetworkMessage message) {
        announce(named(message, "reporter"), named(message, "target"),
                message.get("reason", ""), Long.parseLong(message.get("id", "0")), message.source());
    }

    /** A player in a message from another server; one before 2.6 does not say whose name it is. */
    private static Function<CommandSender, String> named(NetworkMessage message, String role) {
        String name = message.get(role, "?");
        String id = message.get(role + "-id", "");
        return id.isEmpty() ? reader -> name : reader -> PlayerNames.shownTo(reader, UUID.fromString(id), name);
    }

    /**
     * The clickable alert for the staff online here - {@code /admin reports
     * view <id>} works on every server, the database is shared.
     *
     * @param server where it was filed, {@code null} for this server
     */
    private void announce(
            Function<CommandSender, String> reporter, Function<CommandSender, String> target, String reason, long id, String server) {
        Notification alert = Notification.personal(
                reader -> (server == null ? "" : messages.get(MessageKey.of("reports.notify.from-server"), server))
                        + messages.get(MessageKey.of("reports.notify.new"), reporter.apply(reader), target.apply(reader), reason, Long.toString(id)));
        boolean sound = settings.get(ReportsSettings.NOTIFY_SOUND);
        scheduler.runOnMainThread(() -> {
            notifications.notifyStaff(ReportsAlerts.NEW, alert);
            if (sound) {
                alerts.receivers(ReportsAlerts.NEW)
                        .forEach(player -> player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f));
            }
        });
    }
}
