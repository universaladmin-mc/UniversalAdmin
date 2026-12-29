package dev.universaladmin.telemetry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.settings.YamlSettingsService;
import dev.universaladmin.update.UpdateTarget;
import dev.universaladmin.update.UpdateTargets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What is reported about extensions, and what keeps the reports of one server apart. */
class ExtensionTelemetryTest {

    private static final Logger LOGGER = Logger.getLogger("telemetry-test");
    private static final TelemetryEnvironment ENVIRONMENT = new TelemetryEnvironment("2.6.0", "1.21.11", 21);

    @TempDir
    private Path dataFolder;
    private final YamlConfiguration config = new YamlConfiguration();
    private final RecordingTelemetryClient client = new RecordingTelemetryClient();
    private final InlineTaskScheduler scheduler = new InlineTaskScheduler();
    private final List<CountedExtension> running = new ArrayList<>(List.of(
            new CountedExtension("universaladmin-tab", "2.1.0"), new CountedExtension("universaladmin-vault", "1.0.0")));
    private SettingsService settings;
    private InstallationIdentityStore identities;
    private ExtensionTelemetry telemetry;
    private Instant now = Instant.parse("2027-01-10T12:00:00Z");
    private Duration pause;

    @BeforeEach
    void start() {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        settings = new YamlSettingsService(registry, () -> config, LOGGER);
        identities = new InstallationIdentityStore(dataFolder, LOGGER);
        TelemetryService service = new TelemetryService(settings, scheduler, client, InstallationIdentity.generate(), ENVIRONMENT,
                () -> new PlayerCounts(3, 20), LOGGER);
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        telemetry = new ExtensionTelemetry(service, identities, ENVIRONMENT, () -> running, Duration.ofMinutes(30), new Random(7), clock);
    }

    /** @return when each heartbeat of {@code pluginId} was sent */
    private List<Instant> run(Duration time, String pluginId) {
        List<Instant> sent = new ArrayList<>();
        for (Instant end = now.plus(time); now.isBefore(end); now = now.plus(pause)) {
            int before = client.sent().size();
            pause = telemetry.tick();
            assertTrue(pause.compareTo(ExtensionTelemetry.LONGEST_PAUSE) <= 0 && !pause.isNegative(), pause::toString);
            assertTrue(client.sent().size() <= before + 1, "never two at once");
            client.sent().stream().skip(before).filter(payload -> payload.pluginId().equals(pluginId)).forEach(payload -> sent.add(now));
        }
        return sent;
    }

    @Test
    void anExtensionIsReportedWithItsOwnNameVersionAndId() {
        run(Duration.ofHours(1), "universaladmin-tab");

        TelemetryPayload tab = first("universaladmin-tab");
        assertEquals("2.1.0", tab.pluginVersion());
        assertEquals("1.21.11", tab.minecraftVersion());
        assertEquals(21, tab.javaMajorVersion());
        assertEquals(3, tab.onlinePlayers());
        assertEquals(20, tab.maxPlayers());
        assertEquals("1.0.0", first("universaladmin-vault").pluginVersion());
    }

    @Test
    void theIdsOfOneServerHaveNothingInCommonAndStay() {
        run(Duration.ofHours(3), "universaladmin-tab");

        Set<String> ids = new HashSet<>(Set.of(identities.loadOrCreate().value()));
        client.sent().forEach(payload -> ids.add(payload.installationId()));
        assertEquals(3, ids.size(), "one for UniversalAdmin and one for each extension, the same every time");

        InstallationIdentityStore afterRestart = new InstallationIdentityStore(dataFolder, LOGGER);
        assertEquals(first("universaladmin-tab").installationId(), afterRestart.loadOrCreate("universaladmin-tab").value());
        assertEquals(first("universaladmin-vault").installationId(), afterRestart.loadOrCreate("universaladmin-vault").value());
        assertEquals(identities.loadOrCreate(), afterRestart.loadOrCreate());
    }

    @Test
    void everyExtensionHasItsOwnTimes() {
        Instant started = now;

        List<Instant> tab = run(Duration.ofHours(12), "universaladmin-tab");

        assertTrue(Duration.between(started, tab.getFirst()).compareTo(TelemetryScheduler.INITIAL_DELAY) >= 0, tab::toString);
        for (int i = 1; i < tab.size(); i++) {
            Duration gap = Duration.between(tab.get(i - 1), tab.get(i));
            assertTrue(gap.toMinutes() >= 30 && gap.toMinutes() <= 47, gap::toString);
        }
        assertTrue(tab.size() >= 12, tab::toString);
    }

    /** With one timer for all of them, every heartbeat of a server came in the same second of the minute, for days. */
    @Test
    void theSecondOfTheMinuteDoesNotGiveThemAway() {
        Set<Long> seconds = new HashSet<>();
        List<Instant> tab = run(Duration.ofDays(2), "universaladmin-tab");
        tab.forEach(sent -> seconds.add(sent.getEpochSecond() % 60));

        assertTrue(tab.size() > 60, tab::toString);
        assertTrue(seconds.size() > 30, seconds::toString);
    }

    /** Otherwise the first thing it does is to send all of them one after the other. */
    @Test
    void afterAPauseOfTheWholeMachineTheTimesAreDrawnAnew() {
        run(Duration.ofHours(1), "universaladmin-tab");
        int sent = client.sent().size();
        now = now.plus(Duration.ofHours(8));

        run(Duration.ofMinutes(5), "universaladmin-tab");

        assertEquals(sent, client.sent().size());
    }

    @Test
    void switchedOffNothingIsSentOrWritten() {
        config.set("telemetry.enabled", false);
        settings.reload();

        run(Duration.ofHours(3), "universaladmin-tab");

        assertTrue(client.sent().isEmpty());
        assertEquals(0, scheduler.mainThreadHops());
        assertFalse(Files.exists(dataFolder.resolve(InstallationIdentityStore.FILE_NAME)));
    }

    @Test
    void switchedOffWhileRunningItStopsAndOnAgainItDoesNotCatchUp() {
        run(Duration.ofHours(1), "universaladmin-tab");
        int sent = client.sent().size();
        config.set("telemetry.enabled", false);
        settings.reload();
        run(Duration.ofHours(3), "universaladmin-tab");
        assertEquals(sent, client.sent().size());

        config.set("telemetry.enabled", true);
        settings.reload();
        run(Duration.ofMinutes(5), "universaladmin-tab");

        assertEquals(sent, client.sent().size(), "all of them overdue at once would belong together");
    }

    @Test
    void anExtensionThatIsGoneIsNotReported() {
        running.removeIf(extension -> extension.pluginId().equals("universaladmin-tab"));

        run(Duration.ofHours(2), "universaladmin-tab");

        assertEquals(Set.of("universaladmin-vault"), new HashSet<>(client.sent().stream().map(TelemetryPayload::pluginId).toList()));
    }

    @Test
    void onlyOfficialExtensionsCount() {
        assertEquals(Optional.of(new CountedExtension("universaladmin-tab", "2.0.0")), counted("universaladmin-mc/universaladmin-tab"));
        assertEquals(Optional.of(new CountedExtension("universaladmin-tab", "2.0.0")), counted("UniversalAdmin-MC/UniversalAdmin-TAB"));
        for (String other : List.of(UpdateTargets.CORE_REPOSITORY, "someone/universaladmin-tab", "universaladmin-mc2/universaladmin-tab",
                "universaladmin-mc/website", "universaladmin-mc/universaladmin-tab?x")) {
            assertEquals(Optional.empty(), counted(other), other);
        }
    }

    /** /admin update shows it, the statistics are about what is used. */
    @Test
    void oneThatIsSwitchedOffDoesNotCount() {
        assertEquals(Optional.empty(), CountedExtension.of(new UpdateTarget("Tab", "universaladmin-mc/universaladmin-tab", "tab-",
                "2.0.0", Path.of("tab.jar"), false, true)));
    }

    /** A version of an extension that somebody made for themselves keeps its name and its package, but it is not ours. */
    @Test
    void oneThatNamesNoRepositoryDoesNotCount() {
        assertEquals(Optional.empty(), CountedExtension.of(new UpdateTarget("Tab", "universaladmin-mc/universaladmin-tab", "tab-",
                "2.0.0", Path.of("tab.jar"), true, true)));
    }

    private static Optional<CountedExtension> counted(String repository) {
        return CountedExtension.of(new UpdateTarget("Tab", repository, "tab-", "2.0.0", Path.of("tab.jar")));
    }

    private TelemetryPayload first(String pluginId) {
        return client.sent().stream().filter(payload -> payload.pluginId().equals(pluginId)).findFirst().orElseThrow();
    }
}
