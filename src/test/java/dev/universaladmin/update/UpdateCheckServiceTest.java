package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.settings.YamlSettingsService;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/**
 * The behavioural guarantees an update check makes: off means no request at
 * all, a GitHub outage is a non-event, a matching version stays quiet, a
 * newer one notifies staff - and is downloaded on its own within the same
 * major version - for UniversalAdmin and every extension with an update
 * source.
 */
class UpdateCheckServiceTest {

    private static final Logger LOGGER = Logger.getLogger("update-check-test");
    private static final AlertKind ALERT = CoreAlert.of("updates", PermissionNode.core("update.notify"), Material.NETHER_STAR);
    private static final MessageService MESSAGES = (key, args) -> key.value() + ":" + args[2] + ":" + args[0];

    private final AtomicReference<YamlConfiguration> config = new AtomicReference<>(configOf(""));
    private final InlineTaskScheduler scheduler = new InlineTaskScheduler();
    private final RecordingNotificationService notifications = new RecordingNotificationService();
    private final List<String> staged = new ArrayList<>();
    private final UpdateStager stager = (target, release) -> staged.add(target.name() + " " + release.version());
    private final UpdateTargets targets = new UpdateTargets();

    private SettingsService settings() {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        return new YamlSettingsService(registry, config::get, LOGGER);
    }

    private UpdateCheckService serviceWith(Function<String, GitHubReleaseClient> clients, SettingsService settings) {
        return new UpdateCheckService(settings, scheduler, targets, clients, stager, notifications, MESSAGES, ALERT,
                LOGGER);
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
        assertEquals(2, notifications.notified().size(), "every check repeats the notice");
        assertEquals(List.of("update.downloaded:UniversalAdmin:1.6.0"), service.pendingNotices());
        assertEquals(Map.of("UniversalAdmin", "1.6.0"), service.waitingForRestart());
        assertEquals(Map.of(), service.notDownloaded());
    }

    @Test
    void aNewMajorVersionWaitsForAStaffMember() {
        core("1.5.0");
        UpdateCheckService service = serviceWith(fixedRelease("v2.0.0"), settings());

        service.checkNow();

        assertTrue(staged.isEmpty());
        assertEquals(List.of("update.available:UniversalAdmin:2.0.0"), service.pendingNotices());
        assertTrue(service.waitingForRestart().isEmpty(), "nothing a restart would install");
        assertEquals(Map.of("UniversalAdmin", "2.0.0"), service.notDownloaded());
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
        assertEquals(List.of("update.downloaded:UniversalAdmin:2.1.0"), service.pendingNotices());
    }

    @Test
    void olderVersionsThanTheOneItNamesWait() {
        core("1.10.0");
        serviceWith(releaseWithMarker("v3.0.0", "auto-update-from-2.0.0.txt"), settings()).checkNow();
        core("1.0.0-rc.1");
        serviceWith(releaseWithMarker("v2.0.0", "auto-update-from-1.0.0.txt"), settings()).checkNow();

        assertTrue(staged.isEmpty());
        assertEquals(2, notifications.notified().size(), "staff still hear about it");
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
        assertEquals(1, notifications.notified().size());
    }

    /**
     * What the build and the release workflow produce has to match what the
     * updater looks for - nothing else would notice a difference.
     */
    @Test
    void theBuildWritesTheNameTheUpdaterLooksFor() throws IOException {
        assertTrue(java.nio.file.Files.readString(Path.of("build.gradle.kts"))
                .contains("\"" + GitHubRelease.AUTO_UPDATE_FROM_PREFIX + "$from.txt\""));
        assertTrue(java.nio.file.Files.readString(Path.of(".github/workflows/release.yml"))
                .contains("'" + GitHubRelease.AUTO_UPDATE_FROM_PREFIX + "*.txt'"));
        java.util.Properties properties = new java.util.Properties();
        try (var reader = java.nio.file.Files.newBufferedReader(Path.of("gradle.properties"))) {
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
        UpdateCheckService service = new UpdateCheckService(settings(), scheduler, targets, repository -> () -> {
            if (!repository.equals(UpdateTargets.CORE_REPOSITORY)) {
                throw new IOException("no release published yet (HTTP 404)");
            }
            return new GitHubRelease("v1.6.0", "https://example.com", false, List.of());
        }, stager, notifications, MESSAGES, ALERT, logger);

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
        UpdateCheckBootstrap.ReleaseClients clients = new UpdateCheckBootstrap.ReleaseClients("1.5.0");
        try (UpdateCheckBootstrap checks = UpdateCheckBootstrap.start(settings, scheduler, targets, clients, stager,
                notifications, MESSAGES, ALERT, new java.util.Random(1), LOGGER)) {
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
        assertEquals(1, notifications.notified().size());
        assertEquals("1.6.0", service.latestKnown("UniversalAdmin").orElseThrow().version());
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
        assertEquals(List.of("update.downloaded:UniversalAdminDiscord:1.6.1"), service.pendingNotices());
    }

    @Test
    void staysQuietWhenAlreadyOnTheLatestVersion() {
        core("0.1.0-alpha");
        UpdateCheckService service = serviceWith(fixedRelease("v0.1.0-alpha"), settings());

        service.checkNow();

        assertTrue(notifications.notified().isEmpty());
        assertTrue(service.pendingNotices().isEmpty());
        assertEquals("0.1.0-alpha", service.latestKnown("UniversalAdmin").orElseThrow().version());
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
        assertTrue(notifications.notified().isEmpty());
    }

    @Test
    void aFailingRequestNeverPropagatesAndLeavesNoLatestKnownRelease() {
        core("0.1.0-alpha");
        UpdateCheckService service = serviceWith(repository -> () -> {
            throw new IOException("connection refused");
        }, settings());

        assertDoesNotThrow(service::checkNow);
        assertDoesNotThrow(service::checkNow);

        assertTrue(service.latestKnown("UniversalAdmin").isEmpty());
        assertTrue(notifications.notified().isEmpty());
    }

    @Test
    void turningItOffAtRuntimeStopsTheNextCheck() {
        core("0.1.0-alpha");
        SettingsService settings = settings();
        UpdateCheckService service = serviceWith(fixedRelease("v0.2.0"), settings);

        service.checkNow();
        assertEquals(1, notifications.notified().size());

        config.set(configOf("update:\n  check-for-updates: false\n"));
        settings.reload();
        service.checkNow();

        assertEquals(1, notifications.notified().size(), "no further check after check-for-updates: false");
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

    private static final class RecordingNotificationService implements NotificationService {
        private final List<Notification> notified = new ArrayList<>();

        @Override
        public void notifyPlayer(UUID playerId, Notification notification) {
        }

        @Override
        public void notifyStaff(PermissionNode requiredPermission, Notification notification) {
            notified.add(notification);
        }

        @Override
        public void broadcast(Component message) {
        }

        @Override
        public void broadcastTitle(Component title, Component subtitle, Duration fadeIn, Duration stay, Duration fadeOut) {
        }

        @Override
        public void broadcastActionBar(Component message) {
        }

        List<Notification> notified() {
            return notified;
        }
    }
}
