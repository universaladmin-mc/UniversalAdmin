package dev.universaladmin.update;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Backs {@code /admin update confirm [plugin]} and the buttons of the updates
 * page: stages what the actor was shown ({@link ShownUpdates}) in the update
 * folder (see {@link UpdateDownloader}), applied by the server at the next
 * restart. Unlike the automatic download it also takes a new major version: a
 * staff member saw it and asked for it.
 *
 * <p>Exactly what was shown, or nothing: GitHub is asked again first, and if
 * there is another release or another jar by now - or the list is too old - the
 * action fails with {@link FailureReason#CONFLICT} and the frontend shows the
 * new list. Whoever confirms while a download is running is told that at once.
 *
 * <p>UniversalAdmin comes first. An extension that needs the new one is only
 * staged once UniversalAdmin is, so a failed download never leaves an
 * extension that does not start. A plugin whose release cannot be downloaded
 * is reported; the others are still updated.
 *
 * <p>The input is the name of the one plugin to install, {@code null} for all.
 */
public final class ApplyUpdateAction implements Action<String, List<UpdateApplyResult>> {

    public static final ActionId ID = ActionId.core("update.apply");

    private final TaskScheduler scheduler;
    private final UpdateFinder finder;
    private final ShownUpdates shown;
    private final UpdateState state;
    private final UpdateInstaller installer;
    private final Logger logger;

    public ApplyUpdateAction(TaskScheduler scheduler, UpdateFinder finder, ShownUpdates shown, UpdateState state,
            UpdateInstaller installer, Logger logger) {
        this.scheduler = scheduler;
        this.finder = finder;
        this.shown = shown;
        this.state = state;
        this.installer = installer;
        this.logger = logger;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<List<UpdateApplyResult>>> execute(ActionContext context, String plugin) {
        Optional<UpdateList> list = shown.of(context.actor());
        if (list.isEmpty()) {
            return CompletableFuture.completedFuture(
                    ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("update.confirm.look-first")));
        }
        return scheduler.supplyAsync(() -> {
            if (!installer.begin()) {
                return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("update.confirm.busy"));
            }
            try {
                return install(list.get(), plugin);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ActionResult.failure(FailureReason.INTERNAL_ERROR, "Interrupted while updating.");
            } finally {
                installer.finish();
            }
        });
    }

    private ActionResult<List<UpdateApplyResult>> install(UpdateList list, String plugin) throws InterruptedException {
        List<UpdateEntry> chosen = list.installable();
        if (plugin != null) {
            Optional<UpdateEntry> named = list.find(plugin);
            if (named.isEmpty()) {
                return ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("update.confirm.unknown"), plugin);
            }
            chosen = named.filter(chosen::contains).map(entry -> withCore(list, entry)).orElse(List.of());
        }
        chosen = chosen.stream().filter(entry -> !state.isStaged(entry.target(), entry.newest())).toList();
        if (chosen.isEmpty()) {
            return plugin == null ? ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("update.confirm.nothing"))
                    : ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("update.confirm.nothing-for"), plugin);
        }

        List<UpdateApplyResult> results = new ArrayList<>();
        List<UpdateEntry> toStage = new ArrayList<>();
        for (UpdateEntry entry : chosen) {
            try {
                GitHubRelease latest = finder.latest(entry.target());
                if (!latest.version().equals(entry.newest())) {
                    return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("update.confirm.changed"),
                            entry.name(), latest.version());
                }
                if (!latest.hasTheSameJarAs(entry.release(), entry.target().assetPrefix())) {
                    return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("update.confirm.exchanged"),
                            entry.name(), latest.version());
                }
                toStage.add(new UpdateEntry(entry.target(), entry.status(), latest, entry.withCore(), null, null));
            } catch (IOException | RuntimeException e) {
                results.add(failed(entry, e));
            }
        }
        for (UpdateEntry entry : toStage) {
            results.add(stage(entry));
        }
        return ActionResult.success(List.copyOf(results));
    }

    /** What installing {@code entry} alone means: UniversalAdmin as well, if that is what the list said. */
    private static List<UpdateEntry> withCore(UpdateList list, UpdateEntry entry) {
        return entry.withCore() ? List.of(list.core().orElseThrow(), entry) : List.of(entry);
    }

    private UpdateApplyResult stage(UpdateEntry entry) throws InterruptedException {
        try {
            installer.install(entry.target(), entry.release());
            return new UpdateApplyResult(entry.name(), entry.newest(), null);
        } catch (IOException | RuntimeException e) {
            return failed(entry, e);
        }
    }

    private UpdateApplyResult failed(UpdateEntry entry, Exception e) {
        logger.warning(() -> "Could not update " + entry.name() + " to " + entry.newest() + ": " + UpdateProblem.inLog(e));
        return new UpdateApplyResult(entry.name(), entry.newest(), UpdateProblem.of(e));
    }

    /**
     * What was installed and what was not, for the audit log.
     *
     * @param inWords the text of a problem
     */
    public static AuditDetails auditDetails(ActionResult<List<UpdateApplyResult>> result, Function<UpdateProblem, String> inWords) {
        if (!(result instanceof ActionResult.Success<List<UpdateApplyResult>> success)) {
            return AuditDetails.EMPTY;
        }
        String installed = success.value().stream().filter(UpdateApplyResult::applied)
                .map(update -> update.name() + " " + update.version()).collect(Collectors.joining(", "));
        String failed = success.value().stream().filter(update -> !update.applied())
                .map(update -> update.name() + " " + update.version() + ": " + inWords.apply(update.problem())).collect(Collectors.joining("; "));
        return AuditDetails.builder().newValue(installed.isEmpty() ? null : installed).reason(failed.isEmpty() ? null : failed).build();
    }
}
