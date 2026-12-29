package dev.universaladmin.modules.server.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.server.ServerLifecycleService;
import dev.universaladmin.modules.server.ServerLifecycleService.CountdownListener;
import dev.universaladmin.modules.server.ServerLifecycleService.PendingAction;
import dev.universaladmin.modules.server.ServerSettings;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.Collection;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

/**
 * Restarts or stops the server at once, or in so many minutes - see
 * {@link ServerLifecycleService}. {@link RestartAction} and
 * {@link ShutdownAction} do it after the configured countdown.
 */
public final class StopInAction implements Action<StopRequest, Void> {

    /** Minutes before it at which players are told, next to the configured seconds. */
    private static final int[] MINUTES = {60, 30, 15, 10, 5, 2, 1};

    private final ActionId id;
    private final PendingAction what;
    private final TaskScheduler scheduler;
    private final ServerLifecycleService lifecycleService;
    private final SettingsService settings;
    private final MessageService messages;

    private StopInAction(ActionId id, PendingAction what, TaskScheduler scheduler, ServerLifecycleService lifecycleService,
            SettingsService settings, MessageService messages) {
        this.id = id;
        this.what = what;
        this.scheduler = scheduler;
        this.lifecycleService = lifecycleService;
        this.settings = settings;
        this.messages = messages;
    }

    public static StopInAction restart(TaskScheduler scheduler, ServerLifecycleService lifecycleService, SettingsService settings,
            MessageService messages) {
        return new StopInAction(ServerActionIds.RESTART_IN, PendingAction.RESTART, scheduler, lifecycleService, settings, messages);
    }

    public static StopInAction shutdown(TaskScheduler scheduler, ServerLifecycleService lifecycleService, SettingsService settings,
            MessageService messages) {
        return new StopInAction(ServerActionIds.SHUTDOWN_IN, PendingAction.SHUTDOWN, scheduler, lifecycleService, settings, messages);
    }

    @Override
    public ActionId id() {
        return id;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, StopRequest request) {
        CompletableFuture<ActionResult<Void>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            boolean started = lifecycleService.schedule(what, request.reason(), request.in(),
                    warnings(request.in(), ServerSettings.countdownSteps(settings)), reasonAfterTheFirstWarning(request));
            future.complete(started ? ActionResult.success(null, MessageKey.of(result(request.in())), DurationParser.format(request.in()))
                    : ActionResult.failure(ActionResult.FailureReason.CONFLICT, MessageKey.of("server.action.already-pending")));
        });
        return future;
    }

    private CountdownListener reasonAfterTheFirstWarning(StopRequest request) {
        return new CountdownListener() {

            private boolean told = !request.tellPlayers() || request.reason() == null;

            @Override
            public void warned(int remainingSeconds) {
                if (!told) {
                    told = true;
                    lifecycleService.broadcast(() -> messages.get(MessageKey.of("server.action.countdown-reason"), request.reason()));
                }
            }
        };
    }

    private String result(Duration in) {
        String text = what == PendingAction.RESTART ? "server.result.restart" : "server.result.shutdown";
        return text + (in.isZero() ? "-now" : "-in");
    }

    /** Players hear of it at once, then at the usual minutes, then at the configured seconds. */
    static Collection<Integer> warnings(Duration in, Collection<Integer> configured) {
        TreeSet<Integer> warnings = new TreeSet<>(configured);
        for (int minutes : MINUTES) {
            warnings.add(minutes * 60);
        }
        int all = (int) in.toSeconds();
        warnings.add(all);
        return warnings.headSet(all, true);
    }
}
