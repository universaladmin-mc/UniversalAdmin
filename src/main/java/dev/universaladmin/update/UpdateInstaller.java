package dev.universaladmin.update;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Downloads a version and remembers that it waits for the restart - for
 * whoever confirmed it ({@link ApplyUpdateAction}) and for the automatic
 * download ({@link DownloadUpdateAction}), only one of them at a time.
 */
public final class UpdateInstaller {

    private final UpdateState state;
    private final UpdateStager stager;
    private final ReentrantLock busy = new ReentrantLock();

    public UpdateInstaller(UpdateState state, UpdateStager stager) {
        this.state = state;
        this.stager = stager;
    }

    /** {@code false} if somebody else is at it. After {@code true} the same thread has to call {@link #finish()}. */
    boolean begin() {
        return busy.tryLock();
    }

    void finish() {
        busy.unlock();
    }

    /**
     * Blocks.
     *
     * @return where the new version waits
     * @throws IOException if it was not downloaded, or if the server would start with plugins that do not fit together
     */
    Path install(UpdateTarget target, GitHubRelease release) throws IOException, InterruptedException {
        if (!state.fitsUniversalAdmin(target, release)) {
            String needed = release.neededUniversalAdmin().orElseThrow();
            throw new UpdateException("it needs UniversalAdmin " + needed + " or newer, which is not there and was not downloaded",
                    UpdateProblem.Reason.NEEDS_UNIVERSALADMIN, needed);
        }
        Optional<String> needsTheOther = target.isCore() ? state.neededNewerThan(release.version()) : Optional.empty();
        if (needsTheOther.isPresent()) {
            throw new UpdateException(needsTheOther.get() + " is downloaded and needs a newer one",
                    UpdateProblem.Reason.NEEDED_NEWER, needsTheOther.get());
        }
        try {
            Path file = stager.stage(target, release, state.staged(target).isPresent());
            state.staged(target, release, file);
            return file;
        } catch (UpdateException e) {
            if (e.problem().isAboutTheFile()) {
                state.refused(target, release);
            }
            throw e;
        }
    }
}
