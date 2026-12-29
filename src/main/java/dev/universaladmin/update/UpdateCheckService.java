package dev.universaladmin.update;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Checks whether newer releases exist - of UniversalAdmin and of every
 * extension that registered an update source ({@link UpdateTargets}) - and
 * tells staff and the console about them. With {@code update.auto-download}
 * a newer release that may install itself
 * ({@link GitHubRelease#installsOnItsOwnOver}: the same major version, or one
 * the release declares safe) is downloaded into the update folder right
 * away and applied at the next restart - unless it needs a newer
 * UniversalAdmin than there will be then
 * ({@link GitHubRelease#neededUniversalAdmin}). What would break something or
 * is not sure waits for a staff member as well: a UniversalAdmin that stops an
 * extension ({@link UpdateState#stoppedBy}), and an extension that did not name
 * its repository itself ({@link UpdateTarget#recognized}). So does a version
 * that is older than the one that waits already. The <i>what</i>;
 * {@link UpdateCheckScheduler} owns the <i>when</i>, same split as
 * {@code telemetry.TelemetryService}/{@code TelemetryScheduler}.
 *
 * <p>Only a release that is actually newer by SemVer ordering counts (see
 * {@link SemanticVersion}) - a server running a newer build than the latest
 * GitHub release is never told to "update" to an older one. Every check
 * repeats the notice while an update is pending; staff who join later get
 * it from {@link UpdateJoinListener}.
 */
public final class UpdateCheckService {

    /** Blocks. */
    @FunctionalInterface
    public interface AutomaticDownload {

        /** @see DownloadUpdateAction */
        ActionResult<String> run(UpdateTarget target, GitHubRelease release) throws ExecutionException, InterruptedException;
    }

    private final SettingsService settings;
    private final TaskScheduler scheduler;
    private final UpdateTargets targets;
    private final UpdateFinder finder;
    private final UpdateState state;
    private final AutomaticDownload automatic;
    private final Runnable tellStaff;
    private final Logger logger;

    /** Targets whose check fails since the last success - warned about once. */
    private final Set<String> failing = ConcurrentHashMap.newKeySet();

    /**
     * @param automatic downloads and stages a release's jar
     * @param tellStaff run on the main thread after every check that knows of a newer version
     */
    public UpdateCheckService(
            SettingsService settings,
            TaskScheduler scheduler,
            UpdateTargets targets,
            UpdateFinder finder,
            UpdateState state,
            AutomaticDownload automatic,
            Runnable tellStaff,
            Logger logger) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.targets = Objects.requireNonNull(targets, "targets");
        this.finder = Objects.requireNonNull(finder, "finder");
        this.state = Objects.requireNonNull(state, "state");
        this.automatic = Objects.requireNonNull(automatic, "automatic");
        this.tellStaff = Objects.requireNonNull(tellStaff, "tellStaff");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /**
     * Runs one check of every target if update checking is currently enabled;
     * otherwise does nothing. Returns immediately - the requests and any
     * download run on a background thread via {@link TaskScheduler},
     * notifications are delivered back on the main thread.
     */
    public void checkNow() {
        if (!isEnabled()) {
            return;
        }
        scheduler.runAsync(() -> {
            // UniversalAdmin first: an extension may need the version that is downloaded with it.
            for (UpdateTarget target : targets.all()) {
                if (!check(target)) {
                    return;
                }
            }
            announce();
        });
    }

    /** @return {@code false} if the thread was interrupted - the remaining targets are skipped */
    private boolean check(UpdateTarget target) {
        try {
            GitHubRelease release = finder.latest(target);
            failing.remove(target.name());
            if (SemanticVersion.isNewer(release.version(), target.currentVersion())
                    && isAutoDownload() && release.installsOnItsOwnOver(target.currentVersion())
                    && state.fitsUniversalAdmin(target, release) && state.isNewerThanStaged(target, release.version())
                    && !state.isRefused(target, release)
                    && !target.recognized() && !(target.isCore() && !state.stoppedBy(release).isEmpty())) {
                download(target, release);
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            reportFailure(target, e);
            return true;
        }
    }

    private void download(UpdateTarget target, GitHubRelease release) throws InterruptedException {
        ActionResult<String> result;
        try {
            result = automatic.run(target, release);
        } catch (ExecutionException e) {
            result = ActionResult.internalError(e);
        }
        String name = target.name() + " " + release.version();
        switch (result) {
            case ActionResult.Success<String> done ->
                    logger.info(() -> name + " was downloaded to " + done.value() + " and is applied at the next restart.");
            case ActionResult.Failure<String> failed ->
                    logger.warning(() -> "Could not download " + name + " automatically (" + failed.message() + "). Run /admin update to try again.");
        }
    }

    /** Whether a check right now would actually run - {@code update.check-for-updates} in {@code config.yml}. */
    public boolean isEnabled() {
        return settings.get(CoreSettings.UPDATE_CHECK_ENABLED);
    }

    /** Whether newer releases are downloaded on their own - {@code update.auto-download}. */
    public boolean isAutoDownload() {
        return settings.get(CoreSettings.UPDATE_AUTO_DOWNLOAD);
    }

    private void announce() {
        Map<String, String> available = state.notDownloaded();
        Map<String, String> waiting = state.waitingForRestart();
        Map<String, UpdateState.Staged> withdrawn = state.withdrawn();
        if (!available.isEmpty()) {
            logger.warning(() -> "New versions are available: " + UpdateNotices.names(available)
                    + ". /admin update shows what is new and how to install them.");
        }
        if (!waiting.isEmpty()) {
            logger.warning(() -> "Downloaded and waiting for a restart: " + UpdateNotices.names(waiting) + ".");
        }
        withdrawn.forEach((name, staged) -> logger.warning(() -> name + " " + staged.version() + " waits for a restart, but it is not "
                + "the newest version on GitHub any more and was probably withdrawn. Delete " + staged.file() + " if you do not want it."));
        if (!available.isEmpty() || !waiting.isEmpty()) {
            scheduler.runOnMainThread(tellStaff);
        }
    }

    /**
     * One warning per plugin and run of failures, everything after it at {@code FINE} -
     * same reasoning as {@code TelemetryService#reportFailure}: a GitHub
     * outage or rate limit is not the server owner's problem to fix, and
     * must not fill the log with a repeating warning every interval. Reset
     * on the next successful check, so a later, separate outage still warns
     * once of its own.
     */
    private void reportFailure(UpdateTarget target, Exception e) {
        if (failing.add(target.name())) {
            logger.warning(() -> "Could not check for a new version of " + target.name() + " ("
                    + e.getClass().getSimpleName() + ": " + e.getMessage()
                    + "). This does not affect the server; further occurrences are logged at FINE. "
                    + "Set update.check-for-updates: false in config.yml to stop trying.");
            return;
        }
        logger.log(Level.FINE, "Could not check for a new version of " + target.name() + ".", e);
    }
}
