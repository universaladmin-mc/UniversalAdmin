package dev.universaladmin.update;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.scheduler.TaskScheduler;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Backs {@code /admin update} - fetches the latest release of UniversalAdmin
 * and of every extension with an update source ({@link UpdateTargets}) and
 * stages each newer one in {@code plugins/update/} (see
 * {@link UpdateDownloader}), applied by the server at the next restart. Unlike
 * the automatic download it also takes a new major version: a staff member
 * asked for it. A plugin whose release cannot be fetched or downloaded is
 * reported as failed; the others are still updated.
 */
public final class ApplyUpdateAction implements Action<Void, List<UpdateApplyResult>> {

    public static final ActionId ID = ActionId.core("update.apply");

    private final TaskScheduler scheduler;
    private final UpdateTargets targets;
    private final Function<String, GitHubReleaseClient> clients;
    private final UpdateStager stager;
    private final BiConsumer<String, String> onStaged;
    private final Logger logger;

    /**
     * @param clients  one release client per repository ({@code "owner/name"})
     * @param onStaged told (target name, version) about every staged update - the update check's notices then say "restart"
     */
    public ApplyUpdateAction(TaskScheduler scheduler, UpdateTargets targets, Function<String, GitHubReleaseClient> clients,
            UpdateStager stager, BiConsumer<String, String> onStaged, Logger logger) {
        this.scheduler = scheduler;
        this.targets = targets;
        this.clients = clients;
        this.stager = stager;
        this.onStaged = onStaged;
        this.logger = logger;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<List<UpdateApplyResult>>> execute(ActionContext context, Void input) {
        return scheduler.supplyAsync(() -> {
            List<UpdateApplyResult> results = new ArrayList<>();
            for (UpdateTarget target : targets.all()) {
                try {
                    GitHubRelease release = clients.apply(target.repository()).fetchLatest();
                    if (!SemanticVersion.isNewer(release.version(), target.currentVersion())) {
                        results.add(new UpdateApplyResult(target.name(), false, target.currentVersion()));
                        continue;
                    }
                    stager.stage(target, release);
                    onStaged.accept(target.name(), release.version());
                    results.add(new UpdateApplyResult(target.name(), true, release.version()));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ActionResult.<List<UpdateApplyResult>>failure(ActionResult.FailureReason.INTERNAL_ERROR,
                            "Interrupted while updating " + target.name() + ".");
                } catch (IOException | RuntimeException e) {
                    // One plugin without a reachable release must not hold back the others.
                    logger.warning(() -> "Could not update " + target.name() + ": " + e.getMessage());
                    results.add(UpdateApplyResult.failed(target.name(), target.currentVersion(), e.getMessage()));
                }
            }
            return ActionResult.success(List.copyOf(results));
        });
    }

    /** What was installed, for the audit log - nothing if everything was up to date. */
    public static AuditDetails auditDetails(ActionResult<List<UpdateApplyResult>> result) {
        String installed = result instanceof ActionResult.Success<List<UpdateApplyResult>> success
                ? success.value().stream().filter(UpdateApplyResult::updateApplied)
                        .map(update -> update.name() + " " + update.version()).collect(Collectors.joining(", "))
                : "";
        return installed.isEmpty() ? AuditDetails.EMPTY : AuditDetails.builder().newValue(installed).build();
    }
}
