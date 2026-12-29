package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.module.GuiIcon;
import dev.universaladmin.module.MenuGroup;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.modules.schedule.command.ScheduleCommand;
import dev.universaladmin.modules.schedule.gui.ScheduleGui;
import dev.universaladmin.modules.schedule.gui.ScheduleHomePage;
import dev.universaladmin.modules.schedule.jdbc.JdbcScheduleRepository;
import dev.universaladmin.network.NetworkListener;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.storage.DatabaseType;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * Things the server does on its own at fixed times - announcements, a
 * nightly restart, removing dropped items - managed in the menu. See
 * docs/architecture/decisions/0032-schedule.md.
 */
public final class ScheduleModule implements Module {

    public static final ModuleId ID = ModuleId.core("schedule");

    private static final long SECOND = 20L;
    /**
     * How often the tasks are read again: in network mode for changes whose message got lost, on a shared database
     * without it because there are no messages, otherwise until it worked once.
     */
    private static final long RELOAD_TICKS = 60 * SECOND;

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.builder(ID, "Schedule")
            .description("Announcements, restarts and clean-ups at fixed times.")
            .icon(new GuiIcon("daylight_detector", "Schedule"))
            .menu(ScheduleHomePage.ID, SchedulePermissions.VIEW)
            .menuOrder(35)
            .menuGroup(MenuGroup.SERVER)
            .color(GuiGlass.PINK)
            .build();

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    /** The tables before anything reads them - migrations run between every module's onLoad and onEnable. */
    @Override
    public void onLoad(ModuleContext context) {
        context.registerMigration(new ScheduleMigration());
    }

    @Override
    public void onEnable(ModuleContext context) {
        UniversalAdmin platform = context.platform();
        SettingsService settings = platform.settings();
        TaskScheduler scheduler = platform.scheduler();
        ScheduleSettings.all().forEach(context::registerSetting);
        SchedulePermissions.all().forEach(context::registerPermission);
        context.registerAlert(ScheduleAlerts.TASKS);

        Clock clock = Clock.systemUTC();
        Supplier<ZoneId> zone = () -> ScheduleSettings.zone(settings);
        Kinds kinds = new Kinds(platform.taskKinds(), context.logger());
        ScheduleTexts texts = new ScheduleTexts(platform.messages(), kinds, () -> settings.get(CoreSettings.LANGUAGE));
        TaskRules rules = new TaskRules(kinds, texts, platform.network(), platform.storage().type() == DatabaseType.MYSQL);
        ServerTaskHost host = new ServerTaskHost(platform.actionExecutor(), platform.notifications(), platform.alerts(),
                platform.messages(), platform.network(), rules, texts);
        ScheduleService service = new ScheduleService(
                new JdbcScheduleRepository(platform.storage().dataSource(), scheduler, context.logger()),
                kinds, host, platform.network(), scheduler, clock, zone, context.logger());
        // Runs are actions of the plugin itself, so they are in the audit log like everything staff does.
        service.plannedRun((task, remaining) ->
                !kinds.get(task.kind()).map(TaskKind::routine).orElse(false) || settings.get(ScheduleSettings.AUDIT_ANNOUNCEMENTS)
                        ? platform.actionExecutor().execute(ScheduleActions.RUN, ServerTaskHost.automaticContext(),
                                new ScheduleActions.RunInput(task.id(), task.name(), remaining))
                        : service.run(task.id(), remaining));

        // The other kinds come from the modules that do the work, and from extensions.
        context.registerTaskKind(new CommandsTask(platform.messages(), settings, context.logger()));

        registerActions(context, service, kinds, rules, texts, scheduler);

        ScheduleGui gui = new ScheduleGui(platform.guiFramework(), platform.messages(), service, rules, texts, settings,
                platform.network(), platform.actionExecutor(), scheduler);
        context.registerPage(new ScheduleHomePage(gui));
        context.registerCommand(new ScheduleCommand(service, texts, gui));

        subscribe(context, ScheduleService.NETWORK_TOPIC, message -> service.onNetworkChange());
        subscribe(context, ServerTaskHost.FAILED_TOPIC, host);

        // A tick later: a module switched on later in the start than its migration runs still finds its tables.
        var timers = platform.plugin().getServer().getScheduler();
        context.resources().task(timers.runTaskTimer(platform.plugin(), () -> {
            if (!service.loaded() || platform.network().enabled() || rules.sharedWithoutNetwork()) {
                service.reload().exceptionally(error -> {
                    context.logger().log(Level.WARNING, "Could not read the scheduled tasks - trying again in a minute", error);
                    return null;
                });
            }
        }, 1L, RELOAD_TICKS));
        context.resources().task(timers.runTaskTimer(platform.plugin(), service::tick, SECOND, SECOND));
    }

    private static void subscribe(ModuleContext context, String topic, NetworkListener listener) {
        NetworkService network = context.platform().network();
        network.subscribe(topic, listener);
        context.resources().closeable(() -> network.unsubscribe(topic, listener));
    }

    static void registerActions(
            ModuleContext context, ScheduleService service, Kinds kinds, TaskRules rules, ScheduleTexts texts, TaskScheduler scheduler) {
        String module = ID.key().name();
        NetworkService network = context.platform().network();
        Function<ScheduledTask, String> recorded = task -> texts.recorded(task, network.enabled());
        context.registerAction(ActionDefinition.builder(new ScheduleActions.Create(service, rules, texts, scheduler))
                .permission(SchedulePermissions.MANAGE)
                .module(module)
                .target(draft -> target("new", draft.name()))
                .auditArgs(draft -> List.of(kind(kinds, draft.kind())))
                .auditSummary(draft -> "Created the scheduled task " + draft.name() + " (" + draft.plan().encode() + ")")
                .auditDetails((draft, result) -> changed(result, recorded))
                .build());
        context.registerAction(ActionDefinition.builder(new ScheduleActions.Edit(service, rules, texts, scheduler))
                .permission(SchedulePermissions.MANAGE)
                .module(module)
                .target(input -> target(input.id(), input.draft().name()))
                .auditArgs(input -> List.of(kind(kinds, input.draft().kind())))
                .auditSummary(input -> "Changed the scheduled task " + input.draft().name() + " (" + input.draft().plan().encode() + ")")
                .auditDetails((input, result) -> changed(result, recorded))
                .build());
        context.registerAction(byName(new ScheduleActions.Delete(service, rules, scheduler), "Deleted the scheduled task ")
                .auditDetails((input, result) -> changed(result, recorded)).build());
        context.registerAction(byName(new ScheduleActions.Toggle(true, service, rules, scheduler), "Switched on the scheduled task ").build());
        context.registerAction(byName(new ScheduleActions.Toggle(false, service, rules, scheduler), "Switched off the scheduled task ").build());
        context.registerAction(ActionDefinition.builder(new ScheduleActions.Skip(service, rules, texts, scheduler))
                .permission(SchedulePermissions.MANAGE)
                .module(module)
                .target(input -> target(input.id(), input.name()))
                .auditSummary(input -> "Skipped the next run of the scheduled task " + input.name())
                .build());
        context.registerAction(ActionDefinition.builder(new ScheduleActions.Postpone(service, rules, texts, scheduler))
                .permission(SchedulePermissions.MANAGE)
                .module(module)
                .target(input -> target(input.id(), input.name()))
                .auditArgs(input -> List.of(String.valueOf(input.by().toMinutes())))
                .auditSummary(input -> "Postponed the scheduled task " + input.name() + " by " + input.by().toMinutes() + " minutes")
                .build());
        context.registerAction(ActionDefinition.builder(new ScheduleActions.Run(service, rules, scheduler))
                .permission(SchedulePermissions.MANAGE)
                .module(module)
                .target(input -> target(input.id(), input.name()))
                .auditSummary(input -> "Ran the scheduled task " + input.name())
                .auditFailures()
                .auditDetails((input, result) -> result instanceof ActionResult.Failure<TaskOutcome> failure && failure.messageKey() != null
                        ? AuditDetails.builder().reason(PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(
                                context.platform().messages().get(failure.messageKey(), failure.messageArgs().toArray())))).build()
                        : AuditDetails.EMPTY)
                .build());
    }

    /** The task before and after: a name and a plan do not say that it makes somebody an operator. */
    private static AuditDetails changed(ActionResult<?> result, Function<ScheduledTask, String> recorded) {
        return !(result instanceof ActionResult.Success<?> success) ? AuditDetails.EMPTY : AuditDetails.builder()
                .oldValue(success.metadata().get(ScheduleActions.BEFORE) instanceof ScheduledTask before ? recorded.apply(before) : null)
                .newValue(success.value() instanceof ScheduledTask after ? recorded.apply(after) : null)
                .build();
    }

    private static <R> ActionDefinition.Builder<ScheduleActions.TaskInput, R> byName(
            Action<ScheduleActions.TaskInput, R> action, String summary) {
        return ActionDefinition.builder(action)
                .permission(SchedulePermissions.MANAGE)
                .module(ID.key().name())
                .target(input -> target(input.id(), input.name()))
                .auditSummary(input -> summary + input.name());
    }

    private static Optional<ActionTarget> target(Object id, String name) {
        return Optional.of(ActionTarget.of("scheduled-task", String.valueOf(id), name));
    }

    /** What the task does, as an audit value in the reader's language. */
    private static String kind(Kinds kinds, Key id) {
        return kinds.get(id).map(kind -> "text:" + kind.name().value()).orElseGet(id::toString);
    }
}
