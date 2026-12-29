package dev.universaladmin.update;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * One plugin in the list of {@code /admin update}.
 *
 * @param release     its newest release, {@code null} if it could not be checked
 * @param withCore    it needs a newer UniversalAdmin than the one there will be, and gets it: both are in the list, and
 *                    installing this one installs UniversalAdmin, too
 * @param problem     why it could not be checked or cannot be installed, otherwise {@code null}
 * @param withdrawn   what waits for the restart although GitHub calls an older version the newest by now, otherwise
 *                    {@code null}. If that older one is offered here, it replaces what waits
 */
public record UpdateEntry(UpdateTarget target, Status status, GitHubRelease release, boolean withCore, UpdateProblem problem,
        UpdateState.Staged withdrawn) {

    public enum Status {
        /** It runs the newest version (or one of its own that is newer). */
        CURRENT,
        /** There is a newer version, and it can be installed. */
        AVAILABLE,
        /** {@link UpdateEntry#release()} is downloaded, the next restart uses it. */
        WAITING,
        /** There is a newer version, but it would not start here - {@link UpdateEntry#problem()} says why. */
        BLOCKED,
        /** It could not be checked. */
        UNKNOWN
    }

    /** Written into a link: what else a repository could call its release does not get into the chat. */
    private static final Pattern RELEASE_PAGE = Pattern.compile("https://github\\.com/[A-Za-z0-9._~%/+-]+");

    public UpdateEntry {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(status, "status");
    }

    public String name() {
        return target.name();
    }

    /** The version that is running. */
    public String installed() {
        return target.currentVersion();
    }

    /** The newest version, the one that is running if there is nothing newer. */
    public String newest() {
        return status == Status.CURRENT || release == null ? installed() : release.version();
    }

    /** It may contain breaking changes, so the release notes are worth reading before. */
    public boolean newMajor() {
        return release != null && status != Status.CURRENT && !SemanticVersion.sameMajor(newest(), installed());
    }

    /** The page that says what is new. */
    public Optional<String> releaseNotes() {
        return Optional.ofNullable(release).map(GitHubRelease::htmlUrl).filter(url -> RELEASE_PAGE.matcher(url).matches());
    }
}
