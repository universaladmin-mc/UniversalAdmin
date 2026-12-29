package dev.universaladmin.modules.reports;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.ActionValidator;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.module.GuiIcon;
import dev.universaladmin.module.MenuGroup;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.modules.reports.action.CreateReportAction;
import dev.universaladmin.modules.reports.action.HandleReportActions;
import dev.universaladmin.modules.reports.action.TeleportToReportAction;
import dev.universaladmin.modules.reports.action.UpdateReportAction;
import dev.universaladmin.modules.reports.command.ReportCommands;
import dev.universaladmin.modules.reports.gui.BackToReportEntry;
import dev.universaladmin.modules.reports.gui.ReportListPage;
import dev.universaladmin.modules.reports.gui.ReportsGui;
import dev.universaladmin.modules.reports.gui.ReportsGuiContext;
import dev.universaladmin.modules.reports.gui.ReportsPlayerMenuEntry;
import dev.universaladmin.modules.reports.jdbc.JdbcReportCommentRepository;
import dev.universaladmin.modules.reports.jdbc.JdbcReportRepository;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.permission.TopStaff;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.ReportOverview;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.bukkit.Bukkit;

/**
 * Player reports: {@code /report <player> <reason>} for everyone, with a
 * cooldown and an open-report limit against spam; instant, clickable staff
 * notifications; a reports GUI with claim/resolve/reject and teleports; a
 * "Reports" button on every player profile; and a reminder for staff who
 * join while reports are open. Wiring only - see {@link ReportService} for
 * the rules.
 */
public final class ReportsModule implements Module {

    public static final ModuleId ID = ModuleId.core("reports");

    private static final int MAX_REASON_LENGTH = 256;

    /** How often the open-report count for displays is reloaded (also catches reports filed on other servers). */
    private static final long OPEN_REPORTS_REFRESH_TICKS = 20L * 15;

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.builder(ID, "Reports")
            .description("Players report rule-breakers with /report; staff claim and resolve reports in a GUI.")
            .icon(new GuiIcon("bell", "Reports"))
            .menu(ReportListPage.ID, ReportsPermissions.VIEW)
            .menuOrder(25)
            .menuGroup(MenuGroup.PLAYERS)
            .color(GuiGlass.ORANGE)
            .build();

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onLoad(ModuleContext context) {
        context.registerMigration(new ReportsMigration());
        context.registerMigration(new ReportsServerMigration());
        context.registerMigration(new ReportCommentsMigration());
    }

    @Override
    public void onEnable(ModuleContext context) {
        var platform = context.platform();
        SettingsService settings = platform.settings();
        ReportsSettings.all().forEach(context::registerSetting);
        ReportsPermissions.all().forEach(context::registerPermission);

        JdbcReportCommentRepository comments = new JdbcReportCommentRepository(platform.storage().dataSource(), platform.scheduler());
        ReportService reports = new ReportService(new JdbcReportRepository(platform.storage().dataSource(), platform.scheduler()),
                Clock.systemUTC(), player -> platform.services().get(TopStaff.class).map(top -> top.includes(player))
                        .orElseGet(() -> Bukkit.getOfflinePlayer(player).isOp()));
        context.registerService(ReportService.class, reports);
        // Open-report count for scoreboards and placeholders: refreshed after
        // every report action and every few seconds (reports from other servers).
        OpenReportCount openReports = new OpenReportCount(reports);
        context.registerService(ReportOverview.class, openReports);
        context.subscribe(openReports);
        openReports.refresh();
        context.resources().task(platform.plugin().getServer().getScheduler().runTaskTimer(
                platform.plugin(), openReports::refresh, OPEN_REPORTS_REFRESH_TICKS, OPEN_REPORTS_REFRESH_TICKS));

        String module = ID.key().name();
        CreateReportAction create = new CreateReportAction(
                reports, settings, platform.notifications(), platform.messages(), platform.scheduler(), platform.network(),
                platform.alerts());
        // Network mode: reports filed on the other servers alert the staff here too.
        NetworkListener remoteReports = create::onNetworkMessage;
        platform.network().subscribe(CreateReportAction.NETWORK_TOPIC, remoteReports);
        context.resources().closeable(() -> platform.network().unsubscribe(CreateReportAction.NETWORK_TOPIC, remoteReports));
        context.registerAction(ActionDefinition.builder(create)
                .permission(ReportsPermissions.CREATE)
                .module(module)
                .target(input -> Optional.of(ActionTarget.player(input.targetId(), realName(input))))
                .affectsNobody() // everybody may report anybody, staff included
                .forbidSelfTarget()
                .validator(reasonValidator(settings))
                .auditArgs(input -> List.of(realName(input), input.reason()))
                .auditSummary(input -> "Reported " + realName(input) + ": " + input.reason())
                .auditDetails((input, result) -> result instanceof ActionResult.Success<?> success
                        && success.value() instanceof Report report
                        ? AuditDetails.builder().correlationId("report#" + report.id()).build()
                        : AuditDetails.EMPTY)
                .build());
        ReporterNotices notices = new ReporterNotices(platform.services(), reports, settings, platform.messages());
        platform.services().get(PlayerNotices.class).ifPresent(waiting -> {
            waiting.register(notices);
            context.resources().closeable(() -> waiting.unregister(notices));
        });
        for (UpdateReportAction.Kind kind : UpdateReportAction.Kind.values()) {
            UpdateReportAction update = new UpdateReportAction(kind, reports, settings, platform.notifications(), platform.messages(),
                    platform.scheduler(), platform.network(), notices);
            if (kind == UpdateReportAction.Kind.RESOLVE) {
                // One listener for both ways to close a report - the message says which.
                NetworkListener remoteClosed = update::onNetworkMessage;
                platform.network().subscribe(UpdateReportAction.NETWORK_TOPIC, remoteClosed);
                context.resources().closeable(() -> platform.network().unsubscribe(UpdateReportAction.NETWORK_TOPIC, remoteClosed));
            }
            context.registerAction(ActionDefinition.builder(update)
                    .permission(ReportsPermissions.MANAGE)
                    .module(module)
                    .target(input -> Optional.of(report(input.reportId())))
                    .auditArgs(input -> List.of(input.note() == null || input.note().isBlank() ? "-" : input.note()))
                    .auditSummary(input -> kind.name().charAt(0) + kind.name().substring(1).toLowerCase(java.util.Locale.ROOT)
                            + " report #" + input.reportId() + (input.note() == null || input.note().isBlank() ? "" : ": " + input.note()))
                    .auditDetails((input, result) -> correlated(input.reportId()))
                    .build());
        }
        registerHandling(context, reports, comments);

        HandlerNotices handlers = new HandlerNotices(platform.notifications(), platform.messages(), platform.scheduler(), platform.network());
        reports.onHandedOver(handlers::handedOver);
        NetworkListener remoteHandedOver = handlers::onNetworkMessage;
        platform.network().subscribe(HandlerNotices.NETWORK_TOPIC, remoteHandedOver);
        context.resources().closeable(() -> platform.network().unsubscribe(HandlerNotices.NETWORK_TOPIC, remoteHandedOver));

        context.registerAction(ActionDefinition.builder(new TeleportToReportAction(reports, platform.scheduler(), platform.network()))
                .permission(ReportsPermissions.MANAGE)
                .module(module)
                .notAudited()
                .build());

        ReportVisits visits = new ReportVisits(platform.actions(), Clock.systemUTC());
        context.subscribe(visits);
        ReportsGuiContext guiContext = new ReportsGuiContext(platform.guiFramework(), platform.messages(), platform.scheduler(),
                platform.actionExecutor(), settings, reports, comments, visits, platform.playerMenu(), platform.network(), platform.services());
        context.registerPage(new ReportListPage(guiContext));
        context.registerPlayerMenuEntry(new ReportsPlayerMenuEntry(guiContext));
        context.registerPlayerMenuEntry(new BackToReportEntry(guiContext));
        ReportCommands.all(reports, comments, new ReportsGui(guiContext)).forEach(context::registerCommand);

        context.registerAlert(ReportsAlerts.NEW);
        context.registerAlert(ReportsAlerts.WAITING);
        context.registerListener(new ReportReminderListener(
                reports, settings, platform.messages(), platform.scheduler(), platform.alerts()));
    }

    /** What happens to a report between taking and closing it. */
    private static void registerHandling(ModuleContext context, ReportService reports, ReportCommentRepository comments) {
        String module = ID.key().name();
        context.registerAction(ActionDefinition.builder(new HandleReportActions.Release(reports))
                .permission(ReportsPermissions.MANAGE)
                .module(module)
                .target(id -> Optional.of(report(id)))
                .auditSummary(id -> "Put back report #" + id)
                .auditDetails((id, result) -> correlated(id))
                .build());
        context.registerAction(ActionDefinition.builder(new HandleReportActions.Assign(reports, context.platform().scheduler()))
                .permission(ReportsPermissions.MANAGE)
                .module(module)
                .target(input -> Optional.of(report(input.reportId())))
                .auditArgs(input -> List.of(input.receiver().name()))
                .auditSummary(input -> "Gave report #" + input.reportId() + " to " + input.receiver().name())
                .auditDetails((input, result) -> correlated(input.reportId()))
                .build());
        context.registerAction(ActionDefinition.builder(new HandleReportActions.Comment(reports, comments))
                .permission(ReportsPermissions.MANAGE)
                .module(module)
                .target(input -> Optional.of(report(input.reportId())))
                .validator((action, input) -> input.text().isBlank() || input.text().length() > HandleReportActions.MAX_COMMENT
                        ? Optional.of(ValidationError.of(ActionResult.FailureReason.VALIDATION,
                                MessageKey.of("reports.action.comment-length"), HandleReportActions.MAX_COMMENT))
                        : Optional.empty())
                .auditArgs(input -> List.of(input.text().trim()))
                .auditSummary(input -> "Commented on report #" + input.reportId() + ": " + input.text().trim())
                .auditDetails((input, result) -> correlated(input.reportId()))
                .build());
    }

    private static ActionTarget report(long id) {
        return ActionTarget.of("report", Long.toString(id), "#" + id);
    }

    private static AuditDetails correlated(long reportId) {
        return AuditDetails.builder().correlationId("report#" + reportId).build();
    }

    /** Non-blank, at least {@code reports.min-reason-length}, at most {@value #MAX_REASON_LENGTH} characters. */
    private static ActionValidator<CreateReportAction.Input> reasonValidator(SettingsService settings) {
        return (context, input) -> {
            String reason = input.reason() == null ? "" : input.reason().trim();
            int minimum = settings.get(ReportsSettings.MIN_REASON_LENGTH);
            if (reason.length() < Math.max(1, minimum)) {
                return Optional.of(ValidationError.of(ActionResult.FailureReason.VALIDATION,
                        MessageKey.of("reports.action.reason-too-short"), Math.max(1, minimum)));
            }
            if (reason.length() > MAX_REASON_LENGTH) {
                return Optional.of(ValidationError.of(ActionResult.FailureReason.VALIDATION,
                        MessageKey.of("reports.action.reason-too-long"), MAX_REASON_LENGTH));
            }
            return Optional.empty();
        };
    }

    /** The input has the name the reporter used, which may be a nick. */
    private static String realName(CreateReportAction.Input input) {
        return PlayerNames.real(input.targetId(), input.targetName());
    }
}
