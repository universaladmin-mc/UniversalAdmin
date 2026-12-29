package dev.universaladmin.update;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What is known about the newest releases, and what already waits in
 * {@code plugins/update/} - shared by the check in the background,
 * {@code /admin update} and its menu page, so that they never tell different
 * stories. Safe from any thread; starts empty with every start of the server.
 */
public final class UpdateState {

    private record Seen(GitHubRelease release, Instant at) {
    }

    private final UpdateTargets targets;
    private final Clock clock;
    /** The latest release per target name. */
    private final Map<String, Seen> latest = new ConcurrentHashMap<>();
    /** The version already downloaded into plugins/update/ per target name. */
    private final Map<String, String> staged = new ConcurrentHashMap<>();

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

    void staged(UpdateTarget target, String version) {
        staged.put(target.name(), version);
    }

    boolean isStaged(UpdateTarget target, String version) {
        return version.equals(staged.get(target.name()));
    }

    /** The version that waits in plugins/update/ for the next restart, per target name. */
    public Map<String, String> waitingForRestart() {
        return Map.copyOf(staged);
    }

    /** The newer version of every target that is known but was not downloaded, per target name. */
    public Map<String, String> notDownloaded() {
        Map<String, String> versions = new HashMap<>();
        for (UpdateTarget target : targets.all()) {
            latest(target).map(GitHubRelease::version)
                    .filter(version -> SemanticVersion.isNewer(version, target.currentVersion()) && !isStaged(target, version))
                    .ifPresent(version -> versions.put(target.name(), version));
        }
        return versions;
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
                        .filter(oldest -> SemanticVersion.isOlder(staged.getOrDefault(target.name(), target.currentVersion()), oldest))
                        .map(oldest -> new StoppedExtension(target.name(), target.currentVersion(), oldest)).stream())
                .toList();
    }

    private String universalAdminAfterRestart() {
        return targets.all().stream().filter(UpdateTarget::isCore).findFirst()
                .map(core -> staged.getOrDefault(core.name(), core.currentVersion())).orElse("");
    }
}
