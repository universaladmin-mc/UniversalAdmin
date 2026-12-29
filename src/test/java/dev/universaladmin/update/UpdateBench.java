package dev.universaladmin.update;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Stream;

/** A server with UniversalAdmin 2.5.0, some extensions and a GitHub that says what the test wants. */
final class UpdateBench {

    static final Logger LOGGER = Logger.getLogger("update-test");
    static final String CORE = "UniversalAdmin";
    static final Actor ADMIN = Actor.console();

    final InlineTaskScheduler scheduler = new InlineTaskScheduler();
    /** Official extensions that said nothing themselves. */
    private final List<UpdateTarget> recognized = new ArrayList<>();
    final UpdateTargets targets = new UpdateTargets(() -> recognized);
    /** What GitHub answers per repository: a release, or an exception. */
    private final Map<String, Object> answers = new HashMap<>();
    final List<String> asked = new ArrayList<>();
    final List<String> downloaded = new ArrayList<>();
    final Set<String> brokenDownloads = new HashSet<>();
    Instant now = Instant.parse("2027-01-10T12:00:00Z");
    final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    final UpdateState state = new UpdateState(targets, clock);
    final UpdateFinder finder = new UpdateFinder(scheduler, targets, repository -> () -> answer(repository), state, clock, LOGGER);
    final ShownUpdates shown = new ShownUpdates(clock);
    final UpdateInstaller installer = new UpdateInstaller(state, (target, release, replaces) -> {
        if (brokenDownloads.contains(target.name())) {
            throw new UpdateException("wrong checksum", UpdateProblem.Reason.WRONG_CHECKSUM, target.name() + ".jar");
        }
        downloaded.add(target.name() + " " + release.version());
        return Files.writeString(waiting(target.jarFile().toString()), release.version());
    });
    final CheckUpdatesAction check = new CheckUpdatesAction(finder, shown);
    final ApplyUpdateAction apply = new ApplyUpdateAction(scheduler, finder, shown, state, installer, LOGGER);

    /** The update folder. */
    private final Path folder = temporary();

    private static Path temporary() {
        try {
            Path folder = Files.createTempDirectory("update");
            folder.toFile().deleteOnExit();
            return folder;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Where an update waits for the restart. @param jar the name of the installed one */
    Path waiting(String jar) {
        Path file = folder.resolve(jar);
        file.toFile().deleteOnExit();
        return file;
    }

    /** UniversalAdmin 2.5.0 runs, {@code newest} is its latest release. */
    UpdateBench(String newest) {
        targets.add(new UpdateTarget(CORE, UpdateTargets.CORE_REPOSITORY, UpdateTargets.CORE_ASSET_PREFIX, "2.5.0", Path.of("UniversalAdmin.jar")));
        release(CORE, newest);
    }

    /** An extension with its latest release. @param assets what the release carries besides the jar */
    UpdateBench extension(String name, String installed, String newest, String... assets) {
        targets.add(new UpdateTarget(name, repository(name), name + "-", installed, Path.of(name + ".jar")));
        return release(name, newest, assets);
    }

    /** An extension of this project, e.g. {@code tab}. */
    UpdateBench official(String id, String installed, String newest, String... assets) {
        targets.add(new UpdateTarget(id, repository(id), id + "-", installed, Path.of(id + ".jar")));
        return release(id, newest, assets);
    }

    /** One that switched itself off when the server started. */
    UpdateBench switchedOff(String id, String installed, String newest, String... assets) {
        recognized.add(new UpdateTarget(id, repository(id), id + "-", installed, Path.of(id + ".jar"), false, true));
        return release(id, newest, assets);
    }

    UpdateBench release(String name, String newest, String... assets) {
        answers.put(repository(name), new GitHubRelease("v" + newest, "https://github.com/" + repository(name) + "/releases/tag/v" + newest,
                false, Stream.of(assets).map(asset -> new ReleaseAsset(asset, "https://example.com/" + asset)).toList()));
        return this;
    }

    /** The jar of the release there is, uploaded again: another file with the same name. */
    void uploadsAgain(String name, String version) {
        String jar = (name.equals(CORE) ? UpdateTargets.CORE_ASSET_PREFIX : name + "-") + version + ".jar";
        answers.put(repository(name), new GitHubRelease("v" + version, "https://github.com/" + repository(name) + "/releases/tag/v" + version,
                false, List.of(new ReleaseAsset(jar, "https://example.com/" + jar, "upload " + ++uploads))));
    }

    private int uploads;

    void fails(String name, IOException error) {
        answers.put(repository(name), error);
    }

    void later(Duration time) {
        now = now.plus(time);
    }

    private static String repository(String name) {
        return name.equals(CORE) ? UpdateTargets.CORE_REPOSITORY
                : name.startsWith("universaladmin-") ? "universaladmin-mc/" + name : "someone/" + name;
    }

    private GitHubRelease answer(String repository) throws IOException {
        asked.add(repository);
        if (answers.get(repository) instanceof IOException error) {
            throw error;
        }
        return (GitHubRelease) answers.get(repository);
    }

    /** {@code /admin update}. */
    UpdateList look() {
        return look(ADMIN);
    }

    UpdateList look(Actor actor) {
        return ((ActionResult.Success<UpdateList>) check.execute(new ActionContext(actor, Source.COMMAND), null).join()).value();
    }

    /** {@code /admin update confirm [plugin]}. */
    ActionResult<List<UpdateApplyResult>> confirm(String plugin) {
        return confirm(ADMIN, plugin);
    }

    ActionResult<List<UpdateApplyResult>> confirm(Actor actor, String plugin) {
        return apply.execute(new ActionContext(actor, Source.COMMAND), plugin).join();
    }
}
