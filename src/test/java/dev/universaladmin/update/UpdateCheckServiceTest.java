package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.settings.YamlSettingsService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The behavioural guarantees an update check makes: off means no request at
 * all, a GitHub outage is a non-event, a matching version stays quiet, a
 * newer one notifies staff - and is downloaded on its own within the same
 * major version - for UniversalAdmin and every extension with an update
 * source.
 */
class UpdateCheckServiceTest {

    private static final Logger LOGGER = Logger.getLogger("update-check-test");

    private final AtomicReference<YamlConfiguration> config = new AtomicReference<>(configOf(""));
    private final InlineTaskScheduler scheduler = new InlineTaskScheduler();
    private int notices;
    /** The update folder. */
    @TempDir
    private Path folder;
    private final List<String> staged = new ArrayList<>();
    /** The jar of this version is refused. */
    private String broken = "";
    private final UpdateStager stager = (target, release, replaces) -> {
        staged.add(target.name() + " " + release.version());
        if (release.version().equals(broken)) {
            throw new UpdateException("another version", UpdateProblem.Reason.WRONG_VERSION, "1.0.0");
        }
        return Files.writeString(folder.resolve(target.jarFile().getFileName().toString()), release.version());
    };
    private final UpdateTargets targets = new UpdateTargets();
    private UpdateState state = new UpdateState(targets, Clock.systemUTC());

    private SettingsService settings() {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        return new YamlSettingsService(registry, config::get, LOGGER);
    }

    private UpdateCheckService serviceWith(Function<String, GitHubReleaseClient> clients, SettingsService settings) {
        return serviceWith(clients, settings, LOGGER);
    }

    private UpdateCheckService serviceWith(Function<String, GitHubReleaseClient> clients, SettingsService settings, Logger logger) {
        return new UpdateCheckService(settings, scheduler, targets, finder(clients), state, automatic(), () -> notices++, logger);
    }

    private UpdateCheckService.AutomaticDownload automatic() {
        DownloadUpdateAction action = new DownloadUpdateAction(scheduler, new UpdateInstaller(state, stager));
        return (target, release) -> action.execute(null, new DownloadUpdateAction.Download(target, release)).join();
    }

    private UpdateFinder finder(Function<String, GitHubReleaseClient> clients) {
        return new UpdateFinder(scheduler, targets, clients, state, Clock.systemUTC(), LOGGER);
    }

    private void core(String version) {
        targets.add(new UpdateTarget("UniversalAdmin", UpdateTargets.CORE_REPOSITORY, UpdateTargets.CORE_ASSET_PREFIX, version,
                Path.of("UniversalAdmin.jar")));
    }

    private static YamlConfiguration configOf(String yaml) {
        YamlConfiguration configuration = new YamlConfiguration();
        try {
            configuration.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IllegalStateException(e);
        }
        return configuration;
    }

    private static Function<String, GitHubReleaseClient> fixedRelease(String tagName) {
        return repository -> () -> new GitHubRelease(tagName, "https://example.com/" + tagName, false, List.of());
    }

    @Test
    void downloadsANewerVersionOfTheSameMajorOnceAndSaysRestart() {
        core("1.5.0");
        UpdateCheckService service = serviceWith(fixedRelease("v1.6.0"), settings());

        service.checkNow();
        service.checkNow();

        assertEquals(List.of("UniversalAdmin 1.6.0"), staged, "downloaded once, not on every check");
        assertEquals(2, notices, "every check repeats the notice");
        assertEquals(Map.of("UniversalAdmin", "1.6.0"), state.waitingForRestart());
        assertEquals(Map.of(), state.notDownloaded());
    }

    /** 1.7.0 disappears from GitHub: nothing goes back on its own, but staff hear about it. */
    @Test
    void aVersionThatWasWithdrawnIsNotReplacedByAnOlderOne() {
        core("1.5.0");
        SettingsService settings = settings();
        serviceWith(fixedRelease("v1.7.0"), settings).checkNow();
        serviceWith(fixedRelease("v1.6.1"), settings).checkNow();

        assertEquals(List.of("UniversalAdmin 1.7.0"), staged);
        assertEquals(Map.of("UniversalAdmin", "1.7.0"), state.waitingForRestart());
        assertEquals(Map.of("UniversalAdmin", "1.7.0"), UpdateState.versions(state.withdrawn()));
        assertEquals(Map.of(), state.notDownloaded(), "an older one is not news");

        serviceWith(fixedRelease("v1.7.1"), settings).checkNow();
        assertEquals(Map.of("UniversalAdmin", "1.7.1"), state.waitingForRestart());
        assertEquals(Map.of(), state.withdrawn());
    }

    /** A jar that says it is another version was downloaded with every check, and again after every restart. */
    @Test
    void aFileThatIsOfNoUseIsNotDownloadedAgain() {
        core("1.5.0");
        broken = "1.6.0";
        SettingsService settings = settings();

        serviceWith(fixedRelease("v1.6.0"), settings).checkNow();
        serviceWith(fixedRelease("v1.6.0"), settings).checkNow();
        assertEquals(List.of("UniversalAdmin 1.6.0"), staged);
        assertEquals(Map.of("UniversalAdmin", "1.6.0"), state.notDownloaded(), "staff still see it");

        serviceWith(fixedRelease("v1.6.1"), settings).checkNow();
        assertEquals(Map.of("UniversalAdmin", "1.6.1"), state.waitingForRestart());
    }

    @Test
    void aNewMajorVersionWaitsForAStaffMember() {
        core("1.5.0");
        UpdateCheckService service = serviceWith(fixedRelease("v2.0.0"), settings());

        service.checkNow();

        assertTrue(staged.isEmpty());
        assertEquals(1, notices);
        assertTrue(state.waitingForRestart().isEmpty(), "nothing a restart would install");
        assertEquals(Map.of("UniversalAdmin", "2.0.0"), state.notDownloaded());
    }

    @Test
    void aUniversalAdminThatStopsAnExtensionWaitsForAStaffMember() {
        core("2.0.0");
        targets.add(new UpdateTarget("Tab", "universaladmin-mc/universaladmin-tab", "universaladmin-tab-", "2.1.0", Path.of("tab.jar")));
        UpdateCheckService service = serviceWith(releaseWithMarker("v2.1.0", "needs-universaladmin-tab-2.2.0.txt"), settings());

        service.checkNow();
        assertEquals(List.of(), staged);
        assertEquals(Map.of("UniversalAdmin", "2.1.0"), state.notDownloaded(), "staff hear about it");

        targets.remove("Tab");
        service.checkNow();
        assertEquals(List.of("UniversalAdmin 2.1.0"), staged);
    }

    /** What is only recognized could still be somebody's own version. */
    @Test
    void anExtensionThatDidNotNameItsRepositoryIsNotDownloadedOnItsOwn() {
        UpdateTargets withRecognized = new UpdateTargets(() -> List.of(new UpdateTarget("Tab", "universaladmin-mc/universaladmin-tab",
                "universaladmin-tab-", "2.0.0", Path.of("tab.jar"), false, true)));
        state = new UpdateState(withRecognized, Clock.systemUTC());
        UpdateFinder finder = new UpdateFinder(scheduler, withRecognized, fixedRelease("v2.1.0"), state, Clock.systemUTC(), LOGGER);

        new UpdateCheckService(settings(), scheduler, withRecognized, finder, state, automatic(), () -> notices++, LOGGER).checkNow();

        assertEquals(List.of(), staged);
        assertEquals(Map.of("Tab", "2.1.0"), state.notDownloaded());
        assertEquals(1, notices);
    }

    private static Function<String, GitHubReleaseClient> releaseWithMarker(String tagName, String marker) {
        return repository -> () -> new GitHubRelease(tagName, "https://example.com/" + tagName, false,
                List.of(new ReleaseAsset("universaladmin-core-2.1.0.jar", "https://example.com/jar"),
                        new ReleaseAsset(marker, "https://example.com/marker")));
    }

    @Test
    void aMajorVersionThatDeclaresItselfSafeIsDownloadedOverTheVersionsItNames() {
        core("1.10.0");
        UpdateCheckService service = serviceWith(releaseWithMarker("v2.1.0", "auto-update-from-1.0.0.txt"), settings());

        service.checkNow();

        assertEquals(List.of("UniversalAdmin 2.1.0"), staged);
    }

    @Test
    void olderVersionsThanTheOneItNamesWait() {
        core("1.10.0");
        serviceWith(releaseWithMarker("v3.0.0", "auto-update-from-2.0.0.txt"), settings()).checkNow();
        core("1.0.0-rc.1");
        serviceWith(releaseWithMarker("v2.0.0", "auto-update-from-1.0.0.txt"), settings()).checkNow();

        assertTrue(staged.isEmpty());
        assertEquals(2, notices, "staff still hear about it");
    }

    @Test
    void anUnreadableMarkerProtectsLikeNone() {
        core("1.10.0");
        for (String marker : List.of("auto-update-from-.txt", "auto-update-from-all.txt", "auto-update-from-1.0.0", "auto-update.txt")) {
            serviceWith(releaseWithMarker("v2.0.0", marker), settings()).checkNow();
        }
        assertTrue(staged.isEmpty());
    }

    /** The switch and the file: neither downloads anything against the owner's setting. */
    @Test
    void theMarkerDoesNotOverrideAutoDownload() {
        config.set(configOf("update:\n  auto-download: false\n"));
        core("1.10.0");
        serviceWith(releaseWithMarker("v2.0.0", "auto-update-from-1.0.0.txt"), settings()).checkNow();

        assertTrue(staged.isEmpty());
        assertEquals(1, notices);
    }

    /**
     * What the build and the release workflow produce has to match what the
     * updater looks for - nothing else would notice a difference.
     */
    @Test
    void theBuildWritesTheNameTheUpdaterLooksFor() throws IOException {
        assertTrue(Files.readString(Path.of("build.gradle.kts"))
                .contains("\"" + GitHubRelease.AUTO_UPDATE_FROM_PREFIX + "$from.txt\""));
        assertTrue(Files.readString(Path.of(".github/workflows/release.yml"))
                .contains("'" + GitHubRelease.AUTO_UPDATE_FROM_PREFIX + "*.txt'"));
        java.util.Properties properties = new java.util.Properties();
        try (var reader = Files.newBufferedReader(Path.of("gradle.properties"))) {
            properties.load(reader);
        }
        properties.stringPropertyNames().stream().filter(name -> name.startsWith("autoUpdateFrom.")).forEach(name -> {
            long major = Long.parseLong(name.substring("autoUpdateFrom.".length()));
            assertTrue(SemanticVersion.parse(properties.getProperty(name)).orElseThrow().major() < major, name);
        });
    }

    @Test
    void onePluginThatAlwaysFailsWarnsOnceAndDoesNotHideAnother() {
        core("1.6.0");
        targets.add(new UpdateTarget("Broken", "someone/broken", "broken-", "1.0.0", Path.of("broken.jar")));
        targets.add(new UpdateTarget("Gone", "someone/gone", "gone-", "1.0.0", Path.of("gone.jar")));
        List<String> warnings = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                if (record.getLevel() == java.util.logging.Level.WARNING) {
                    warnings.add(record.getMessage());
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        UpdateCheckService service = serviceWith(repository -> () -> {
            if (!repository.equals(UpdateTargets.CORE_REPOSITORY)) {
                throw new IOException("no release published yet (HTTP 404)");
            }
            return new GitHubRelease("v1.6.0", "https://example.com", false, List.of());
        }, settings(), logger);

        service.checkNow();
        service.checkNow();
        service.checkNow();

        assertEquals(2, warnings.size(), warnings::toString);
        assertTrue(warnings.get(0).contains("Broken") && warnings.get(1).contains("Gone"), warnings::toString);
    }

    /** The timer runs either way - it used to exist only if checks were on at startup. */
    @Test
    void switchingChecksOnAtRuntimeIsEnough() {
        config.set(configOf("update:\n  check-for-updates: false\n"));
        core("1.5.0");
        SettingsService settings = settings();
        try (UpdateCheckBootstrap checks = UpdateCheckBootstrap.start(settings, scheduler, targets, finder(fixedRelease("v1.6.0")),
                state, automatic(), () -> notices++, new java.util.Random(1), LOGGER)) {
            assertFalse(checks.service().isEnabled());
            assertTrue(checks.isTicking());
        }
    }

    @Test
    void withoutAutoDownloadOnlyNotifies() {
        config.set(configOf("update:\n  auto-download: false\n"));
        core("1.5.0");
        UpdateCheckService service = serviceWith(fixedRelease("v1.6.0"), settings());

        service.checkNow();

        assertTrue(staged.isEmpty());
        assertEquals(1, notices);
        assertEquals("1.6.0", state.latest(targets.all().getFirst()).orElseThrow().version());
    }

    @Test
    void extensionsWithAnUpdateSourceAreCheckedFromTheirOwnRepository() {
        core("1.6.0");
        targets.add(new UpdateTarget("UniversalAdminDiscord", "universaladmin-mc/universaladmin-discord", "universaladmin-discord-",
                "1.5.0", Path.of("universaladmin-discord-1.5.0.jar")));
        Map<String, String> latest = Map.of(UpdateTargets.CORE_REPOSITORY, "v1.6.0",
                "universaladmin-mc/universaladmin-discord", "v1.6.1");
        UpdateCheckService service = serviceWith(repository -> () -> new GitHubRelease(latest.get(repository),
                "https://example.com", false, List.of()), settings());

        service.checkNow();

        assertEquals(List.of("UniversalAdminDiscord 1.6.1"), staged);
        assertEquals(Map.of("UniversalAdminDiscord", "1.6.1"), state.waitingForRestart());
    }

    private void extensionThatNeeds(String universalAdmin) {
        targets.add(new UpdateTarget("Tab", "someone/tab", "tab-", "1.0.0", Path.of("tab.jar")));
        needed = "needs-universaladmin-" + universalAdmin + ".txt";
    }

    private String needed;

    private Function<String, GitHubReleaseClient> coreAndTab(String coreTag) {
        return repository -> () -> repository.equals(UpdateTargets.CORE_REPOSITORY)
                ? new GitHubRelease(coreTag, "https://example.com", false, List.of())
                : new GitHubRelease("v1.1.0", "https://example.com", false, List.of(new ReleaseAsset(needed, "https://example.com/needs")));
    }

    @Test
    void anExtensionThatNeedsTheNewUniversalAdminIsDownloadedAfterIt() {
        core("2.5.0");
        extensionThatNeeds("2.6.0");

        serviceWith(coreAndTab("v2.6.0"), settings()).checkNow();

        assertEquals(List.of("UniversalAdmin 2.6.0", "Tab 1.1.0"), staged);
    }

    /** With 3.0 waiting for a staff member, the extension would switch itself off at the next start. */
    @Test
    void anExtensionWaitsWithTheUniversalAdminItNeeds() {
        core("2.5.0");
        extensionThatNeeds("3.0.0");

        serviceWith(coreAndTab("v3.0.0"), settings()).checkNow();

        assertTrue(staged.isEmpty());
        assertEquals(1, notices, "one notice for both");
        assertEquals(Map.of("UniversalAdmin", "3.0.0", "Tab", "1.1.0"), state.notDownloaded());
    }

    @Test
    void staysQuietWhenAlreadyOnTheLatestVersion() {
        core("0.1.0-alpha");
        UpdateCheckService service = serviceWith(fixedRelease("v0.1.0-alpha"), settings());

        service.checkNow();

        assertEquals(0, notices);
        assertTrue(state.notDownloaded().isEmpty() && state.waitingForRestart().isEmpty());
        assertEquals("0.1.0-alpha", state.latest(targets.all().getFirst()).orElseThrow().version());
    }

    @Test
    void disabledMeansZeroRequestsAndZeroWork() {
        config.set(configOf("update:\n  check-for-updates: false\n"));
        core("0.1.0-alpha");
        AtomicRequestCounter counter = new AtomicRequestCounter();
        UpdateCheckService service = serviceWith(repository -> counter, settings());

        service.checkNow();
        service.checkNow();

        assertFalse(service.isEnabled());
        assertEquals(0, counter.requests());
        assertEquals(0, scheduler.mainThreadHops());
        assertEquals(0, scheduler.asyncTasks());
        assertEquals(0, notices);
    }

    @Test
    void aFailingRequestNeverPropagatesAndLeavesNoLatestKnownRelease() {
        core("0.1.0-alpha");
        UpdateCheckService service = serviceWith(repository -> () -> {
            throw new IOException("connection refused");
        }, settings());

        assertDoesNotThrow(service::checkNow);
        assertDoesNotThrow(service::checkNow);

        assertTrue(state.latest(targets.all().getFirst()).isEmpty());
        assertEquals(0, notices);
    }

    @Test
    void turningItOffAtRuntimeStopsTheNextCheck() {
        core("0.1.0-alpha");
        SettingsService settings = settings();
        UpdateCheckService service = serviceWith(fixedRelease("v0.2.0"), settings);

        service.checkNow();
        assertEquals(1, notices);

        config.set(configOf("update:\n  check-for-updates: false\n"));
        settings.reload();
        service.checkNow();

        assertEquals(1, notices, "no further check after check-for-updates: false");
    }

    private static final class AtomicRequestCounter implements GitHubReleaseClient {
        private int requests;

        @Override
        public GitHubRelease fetchLatest() {
            requests++;
            return new GitHubRelease("v0.2.0", "https://example.com", false, List.of());
        }

        int requests() {
            return requests;
        }
    }
}
