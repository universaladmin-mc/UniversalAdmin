package dev.universaladmin.update;

import dev.universaladmin.scheduler.TaskScheduler;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Asks GitHub for the newest release of every {@link UpdateTargets target}
 * and works out what that means for this server. Only looks - it downloads
 * nothing, see {@link ApplyUpdateAction} for that.
 */
public final class UpdateFinder {

    /**
     * Who looks again within this time gets the same answer. GitHub allows 60
     * requests per hour and address, and with eight extensions every look costs
     * nine. Nothing is installed by an old answer: a confirmation asks again.
     */
    static final Duration REMEMBERED = Duration.ofMinutes(5);

    private record Found(UpdateTarget target, GitHubRelease release, UpdateProblem problem) {

        boolean isNewer() {
            return release != null && SemanticVersion.isNewer(release.version(), target.currentVersion());
        }
    }

    private final TaskScheduler scheduler;
    private final UpdateTargets targets;
    private final Function<String, GitHubReleaseClient> clients;
    private final UpdateState state;
    private final Clock clock;
    private final Logger logger;

    /** @param clients one release client per repository ({@code "owner/name"}) */
    public UpdateFinder(TaskScheduler scheduler, UpdateTargets targets, Function<String, GitHubReleaseClient> clients,
            UpdateState state, Clock clock, Logger logger) {
        this.scheduler = scheduler;
        this.targets = targets;
        this.clients = clients;
        this.state = state;
        this.clock = clock;
        this.logger = logger;
    }

    /** Every plugin and how it stands. All are asked at once, so one that does not answer costs its own time only. */
    public CompletableFuture<UpdateList> look() {
        List<CompletableFuture<Found>> answers = targets.all().stream()
                .map(target -> scheduler.supplyAsync(() -> find(target))).toList();
        return CompletableFuture.allOf(answers.toArray(CompletableFuture[]::new))
                .thenApply(done -> list(answers.stream().map(CompletableFuture::join).toList()));
    }

    /** The newest release of {@code target}, asked for right now. Blocks. */
    GitHubRelease latest(UpdateTarget target) throws IOException, InterruptedException {
        GitHubRelease release = clients.apply(target.repository()).fetchLatest();
        state.seen(target, release);
        return release;
    }

    private Found find(UpdateTarget target) {
        try {
            Optional<GitHubRelease> remembered = state.latestWithin(target, REMEMBERED);
            return new Found(target, remembered.isPresent() ? remembered.get() : latest(target), null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Found(target, null, UpdateProblem.of(e));
        } catch (IOException | RuntimeException e) {
            // One plugin without a reachable release must not hold back the others.
            logger.warning(() -> "Could not check " + target.name() + " for updates: " + UpdateProblem.inLog(e));
            return new Found(target, null, UpdateProblem.of(e));
        }
    }

    private UpdateList list(List<Found> found) {
        Optional<Found> core = found.stream().filter(each -> each.target().isCore()).findFirst();
        return new UpdateList(clock.instant(), found.stream().map(each -> entry(each, core)).toList(),
                core.filter(Found::isNewer).map(newer -> state.stoppedBy(newer.release())).orElse(List.of()));
    }

    private UpdateEntry entry(Found found, Optional<Found> core) {
        // The next restart installs what waits, whatever GitHub says by now.
        Optional<UpdateState.Staged> staged = state.staged(found.target());
        if (staged.isPresent() && !replaces(found, staged.get())) {
            return new UpdateEntry(found.target(), UpdateEntry.Status.WAITING, staged.get().release(), false, null, withdrawn(found));
        }
        if (found.problem() != null) {
            return entry(found, UpdateEntry.Status.UNKNOWN, false, found.problem());
        }
        if (!found.isNewer()) {
            return entry(found, UpdateEntry.Status.CURRENT, false, null);
        }
        if (state.fitsUniversalAdmin(found.target(), found.release())) {
            return entry(found, UpdateEntry.Status.AVAILABLE, false, null);
        }
        String needed = found.release().neededUniversalAdmin().orElseThrow();
        if (core.filter(Found::isNewer).filter(newer -> SemanticVersion.isAtLeast(newer.release().version(), needed)).isPresent()) {
            return entry(found, UpdateEntry.Status.AVAILABLE, true, null);
        }
        return entry(found, UpdateEntry.Status.BLOCKED, false, UpdateProblem.of(UpdateProblem.Reason.NEEDS_UNIVERSALADMIN, needed));
    }

    /** Whether {@code found} can be installed instead of what waits: another version, even an older one if nothing needs the newer. */
    private boolean replaces(Found found, UpdateState.Staged staged) {
        return found.isNewer() && !found.release().version().equals(staged.version())
                && !(found.target().isCore() && state.neededNewerThan(found.release().version()).isPresent());
    }

    private UpdateState.Staged withdrawn(Found found) {
        return found.release() == null ? null
                : state.staged(found.target()).filter(staged -> staged.isWithdrawnFor(found.release())).orElse(null);
    }

    private UpdateEntry entry(Found found, UpdateEntry.Status status, boolean withCore, UpdateProblem problem) {
        return new UpdateEntry(found.target(), status, found.release(), withCore, problem, withdrawn(found));
    }
}
