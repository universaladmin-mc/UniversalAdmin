package dev.universaladmin.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * What is known about the newest releases, and what already waits in
 * the update folder - shared by the check in the background,
 * {@code /admin update} and its menu page, so that they never tell different
 * stories. Safe from any thread; starts empty with every start of the server.
 */
public final class UpdateState {

    private record Seen(GitHubRelease release, Instant at) {
    }

    /**
     * A version that waits for the restart.
     *
     * @param file    the jar the server will install
     * @param written when the file was last changed, {@code null} if it was gone at once
     */
    public record Staged(GitHubRelease release, Path file, FileTime written) {

        /**
         * Whether the server will still find it. Staff are told to delete a
         * withdrawn one, and may put a jar of their own in its place.
         */
        private boolean isThere() {
            return written != null && written.equals(lastChange(file));
        }

        private static FileTime lastChange(Path file) {
            try {
                return Files.getLastModifiedTime(file);
            } catch (IOException e) {
                return null;
            }
        }

        String version() {
            return release.version();
        }

        /** @param newest what GitHub calls the latest release now */
        boolean isWithdrawnFor(GitHubRelease newest) {
            return SemanticVersion.isOlder(newest.version(), version());
        }
    }

    private final UpdateTargets targets;
    private final Clock clock;
    /** The latest release per target name. */
    private final Map<String, Seen> latest = new ConcurrentHashMap<>();
    /** What was put into the update folder, per target name. It counts while it {@link Staged#isThere is there}. */
    private final Map<String, Staged> staged = new ConcurrentHashMap<>();
    /** The last release per target name whose jar turned out to be of no use here. */
    private final Map<String, GitHubRelease> refused = new ConcurrentHashMap<>();

    public UpdateState(UpdateTargets targets, Clock clock) {
        this.targets = targets;
        this.clock = clock;
    }

    void seen(UpdateTarget target, GitHubRelease release) {
        latest.put(target.name(), new Seen(release, clock.instant()));
    }

    /** The newest release GitHub named since the start, if it was asked at all. */
    public Optional<GitHubRelease> latest(UpdateTarget target) {
        return Optional.ofNullable(latest.get(target.name())).map(Seen::release);
    }

    /** {@link #latest}, unless GitHub was asked longer ago than {@code age}. */
    Optional<GitHubRelease> latestWithin(UpdateTarget target, Duration age) {
        return Optional.ofNullable(latest.get(target.name()))
                .filter(seen -> !seen.at().plus(age).isBefore(clock.instant())).map(Seen::release);
    }

    void staged(UpdateTarget target, GitHubRelease release, Path file) {
        staged.put(target.name(), new Staged(release, file, Staged.lastChange(file)));
    }

    Optional<Staged> staged(UpdateTarget target) {
        return Optional.ofNullable(staged.get(target.name())).filter(Staged::isThere);
    }

    boolean isStaged(UpdateTarget target, String version) {
        return staged(target).filter(waiting -> waiting.version().equals(version)).isPresent();
    }

    void refused(UpdateTarget target, GitHubRelease release) {
        refused.put(target.name(), release);
    }

    /** Whether the jar of {@code release} was downloaded before and was of no use - that same jar, not one uploaded since. */
    boolean isRefused(UpdateTarget target, GitHubRelease release) {
        GitHubRelease before = refused.get(target.name());
        return before != null && before.version().equals(release.version()) && release.hasTheSameJarAs(before, target.assetPrefix());
    }

    /** The version that waits for the next restart, per target name. */
    public Map<String, String> waitingForRestart() {
        Map<String, Staged> waiting = new HashMap<>(staged);
        waiting.values().removeIf(version -> !version.isThere());
        return versions(waiting);
    }

    /**
     * What waits for the restart although the newest release on GitHub is an
     * older one by now, per target name: it was probably withdrawn.
     */
    public Map<String, Staged> withdrawn() {
        Map<String, Staged> withdrawn = new HashMap<>();
        for (UpdateTarget target : targets.all()) {
            staged(target).filter(waiting -> latest(target).filter(waiting::isWithdrawnFor).isPresent())
                    .ifPresent(waiting -> withdrawn.put(target.name(), waiting));
        }
        return withdrawn;
    }

    static Map<String, String> versions(Map<String, Staged> staged) {
        return staged.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, waiting -> waiting.getValue().version()));
    }

    /** The newer version of every target that is known but was not downloaded, per target name. */
    public Map<String, String> notDownloaded() {
        Map<String, String> versions = new HashMap<>();
        for (UpdateTarget target : targets.all()) {
            latest(target).map(GitHubRelease::version)
                    .filter(version -> SemanticVersion.isNewer(version, target.currentVersion()) && isNewerThanStaged(target, version))
                    .ifPresent(version -> versions.put(target.name(), version));
        }
        return versions;
    }

    /** Whether nothing waits for the restart that is {@code version} or newer. */
    boolean isNewerThanStaged(UpdateTarget target, String version) {
        return staged(target).map(waiting -> SemanticVersion.isNewer(version, waiting.version())).orElse(true);
    }

    /** An extension that waits for the restart and does not run with {@code version} of UniversalAdmin, if there is one. */
    Optional<String> neededNewerThan(String version) {
        return targets.all().stream().filter(target -> !target.isCore())
                .filter(target -> staged(target).flatMap(waiting -> waiting.release().neededUniversalAdmin())
                        .filter(needed -> !SemanticVersion.isAtLeast(version, needed)).isPresent())
                .map(UpdateTarget::name).findFirst();
    }

    /**
     * Whether {@code target} will run with {@code release} after the next
     * restart, as far as UniversalAdmin is concerned: the one that is running,
     * or the newer one that already waits.
     *
     * @see GitHubRelease#neededUniversalAdmin
     */
    boolean fitsUniversalAdmin(UpdateTarget target, GitHubRelease release) {
        return target.isCore() || release.neededUniversalAdmin()
                .map(needed -> SemanticVersion.isAtLeast(universalAdminAfterRestart(), needed)).orElse(true);
    }

    /**
     * The extensions that run now and would not with {@code release} of
     * UniversalAdmin, as far as it says so ({@link GitHubRelease#oldestExtension}).
     * One whose newer version already waits for the restart is asked for that one.
     */
    List<StoppedExtension> stoppedBy(GitHubRelease release) {
        return targets.all().stream().filter(UpdateTarget::running)
                .flatMap(target -> OfficialExtensions.idOf(target.repository()).flatMap(release::oldestExtension)
                        .filter(oldest -> SemanticVersion.isOlder(versionAfterRestart(target), oldest))
                        .map(oldest -> new StoppedExtension(target.name(), target.currentVersion(), oldest)).stream())
                .toList();
    }

    private String universalAdminAfterRestart() {
        return targets.all().stream().filter(UpdateTarget::isCore).findFirst()
                .map(this::versionAfterRestart).orElse("");
    }

    private String versionAfterRestart(UpdateTarget target) {
        return staged(target).map(Staged::version).orElse(target.currentVersion());
    }
}
