package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.doctor.DiskCheck.Disk;
import dev.universaladmin.doctor.DiskCheck.Folder;
import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.network.NetworkRepository.ServerRow;
import dev.universaladmin.network.NetworkRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The disk, plugin and network checks: what is green, what is yellow or red, and what the line says. */
class DoctorChecksTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final long MB = Sizes.MEGABYTE;
    private static final long GB = Sizes.GIGABYTE;

    @TempDir
    Path folder;

    private static List<String> summary(List<HealthResult> results) {
        return results.stream().map(result -> result.status() + " " + result.message()).toList();
    }

    // --- disk ---------------------------------------------------------------

    private static final Folder SERVER = new Folder(Path.of("server"), MessageKey.of("doctor.disk.server-folder"));
    private static final Folder WORLDS = new Folder(Path.of("worlds"), MessageKey.of("doctor.disk.world-folder"));
    private static final Folder PLUGIN = new Folder(Path.of("plugin"), MessageKey.of("doctor.disk.plugin-folder"));

    private static List<HealthResult> disks(IOException onWrite, Disk server, Disk worlds, Disk plugin) throws IOException {
        Map<Path, Disk> disks = Map.of(SERVER.path(), server, WORLDS.path(), worlds, PLUGIN.path(), plugin);
        return new DiskCheck(List.of(SERVER, WORLDS, PLUGIN), new DiskCheck.Space() {
            @Override
            public Disk of(Path folder) {
                return disks.get(folder);
            }

            @Override
            public void tryWriting(Path folder) throws IOException {
                assertEquals(PLUGIN.path(), folder, "nowhere else");
                if (onWrite != null) {
                    throw onWrite;
                }
            }
        }).run();
    }

    private static List<HealthResult> disk(long free) throws IOException {
        return disks(null, new Disk("c", free), new Disk("c", free), new Disk("c", free));
    }

    @Test
    void freeSpaceIsCheckedOncePerDisk() throws IOException {
        assertEquals(List.of("OK doctor.disk.ok"), summary(disk(2 * GB)));
        assertEquals(List.of("WARN doctor.disk.low"), summary(disk(2 * GB - 1)));
        assertEquals(List.of("WARN doctor.disk.low"), summary(disk(500 * MB)));
        assertEquals(List.of("FAIL doctor.disk.almost-full"), summary(disk(500 * MB - 1)));
        assertEquals(List.of("OK doctor.disk.ok", "FAIL doctor.disk.almost-full"),
                summary(disks(null, new Disk("c", 90 * GB), new Disk("c", 90 * GB), new Disk("d", 499 * MB))));
    }

    /** {@code world-container} in bukkit.yml, or {@code --universe}: the worlds are what fills a disk. */
    @Test
    void worldsOnADiskOfTheirOwnHaveTheirOwnLine() throws IOException {
        List<HealthResult> lines = disks(null, new Disk("c", 90 * GB), new Disk("w", GB), new Disk("c", 90 * GB));

        assertEquals(List.of("OK doctor.disk.ok", "WARN doctor.disk.low"), summary(lines));
        assertEquals(WORLDS.name(), lines.get(1).arguments().get(1));
    }

    /** Many hosts give every server a share of a big disk, and the disk still says that it is half empty. */
    @Test
    void aFolderThatTakesNothingIsRedHoweverMuchIsFree() throws IOException {
        Disk half = new Disk("c", 900 * GB);

        List<HealthResult> lines = disks(new IOException("Disk quota exceeded"), half, half, half);

        assertEquals(List.of("FAIL doctor.disk.no-write", "OK doctor.disk.ok"), summary(lines));
        assertEquals(new PrivateText("IOException: Disk quota exceeded", "IOException"), lines.getFirst().arguments().get(1));
    }

    /** One folder that cannot be asked does not take the red line of another one with it. */
    @Test
    void aMissingFolderIsALineOfItsOwn() throws IOException {
        Path gone = folder.resolve("gone");

        assertEquals(List.of("OK doctor.disk.ok", "WARN doctor.disk.not-found"),
                kinds(DiskCheck.of(folder, gone, folder).run()));
        assertEquals(List.of("FAIL doctor.disk.no-write", "OK doctor.disk.ok", "WARN doctor.disk.not-found"),
                kinds(DiskCheck.of(folder, folder.resolve("no-worlds"), gone).run()), "the plugin folder is not named twice");
    }

    /** How much is free on the machine that runs the tests is not known. */
    private static List<String> kinds(List<HealthResult> lines) {
        return summary(lines).stream().map(line -> line.replaceFirst("^\\w+ doctor\\.disk\\.(ok|low|almost-full)$", "OK doctor.disk.ok")).toList();
    }

    @Test
    void withoutANumberThereIsNoLine() throws IOException {
        assertEquals(List.of(), disk(-1));
    }

    @Test
    void theRealDiskAnswersAndNothingIsLeftBehind() throws IOException {
        assertEquals(1, DiskCheck.of(folder, folder, folder).run().size());
        try (var files = Files.list(folder)) {
            assertEquals(0, files.count());
        }
        assertEquals("doctor.disk.no-write", DiskCheck.of(folder, folder, Files.createFile(folder.resolve("file"))).run()
                .getFirst().message().value());
    }

    @Test
    void sizesAreWholeNumbers() {
        assertEquals("0 MB", Sizes.text(0));
        assertEquals("312 MB", Sizes.text(312 * MB));
        assertEquals("10239 MB", Sizes.text(10 * GB - MB));
        assertEquals("48 GB", Sizes.text(48 * GB + 700 * MB));
    }

    // --- plugins ------------------------------------------------------------

    @Test
    void pluginsThatDoNotRunAndPluginsWithErrorsAreListed() throws Exception {
        PluginErrors errors = new PluginErrors(CLOCK);
        ServerFacts facts = new ServerFacts(true, "", 0, List.of(new PluginFact("Essentials", "1.0", true, false),
                new PluginFact("Broken", "1.0", false, false), new PluginFact("Old", "1.0", false, false),
                new PluginFact("TicketBridge", "0.3", false, true)));

        List<HealthResult> results = new PluginCheck(() -> facts, errors, CLOCK).run();

        assertEquals(List.of("FAIL doctor.plugins.extension-stopped", "WARN doctor.plugins.stopped"), summary(results));
        assertEquals(List.of("TicketBridge", "0.3"), results.getFirst().arguments());
        assertEquals(List.of("Broken, Old"), results.get(1).arguments());
        assertEquals(List.of("OK doctor.plugins.ok"),
                summary(new PluginCheck(() -> new ServerFacts(true, "", 0, facts.plugins().subList(0, 1)), errors, CLOCK).run()));
    }

    // --- network ------------------------------------------------------------

    private static ServerRow server(String name, String version, Duration silentFor) {
        return new ServerRow(name, 0, 20, 20, version, NOW.minus(Duration.ofDays(30)), NOW.minus(silentFor));
    }

    /** This server, started an hour ago. */
    private static NetworkCheck.Own own(String name, boolean nameConfirmed) {
        return new NetworkCheck.Own(name, nameConfirmed, NOW.minus(Duration.ofHours(1)));
    }

    private static List<HealthResult> network(Duration offset, ServerRow... servers) throws Exception {
        return network(own("lobby", true), offset, servers);
    }

    /** @param offset how far the database's clock is ahead; the rows are in its time */
    private static List<HealthResult> network(NetworkCheck.Own own, Duration offset, ServerRow... servers) throws Exception {
        NetworkRepository repository = mock(NetworkRepository.class);
        when(repository.clockOffset()).thenReturn(CompletableFuture.completedFuture(offset));
        when(repository.servers()).thenReturn(CompletableFuture.completedFuture(List.of(servers)));
        Clock ownClock = Clock.fixed(NOW.minus(offset), ZoneOffset.UTC);
        return new NetworkCheck(true, true, () -> own, repository, ownClock).run();
    }

    @Test
    void withoutNetworkModeThereIsNoLineAndWithSqliteItIsRed() throws Exception {
        NetworkRepository unused = mock(NetworkRepository.class);

        assertTrue(new NetworkCheck(false, false, () -> own("lobby", true), unused, CLOCK).run().isEmpty());
        assertEquals(List.of("FAIL doctor.network.needs-server"),
                summary(new NetworkCheck(true, false, () -> own("lobby", true), unused, CLOCK).run()));
    }

    @Test
    void aNetworkWhereEverybodyReportsIsGreen() throws Exception {
        assertEquals(List.of("OK doctor.network.ok"), summary(network(Duration.ofSeconds(-4),
                server("lobby", "2.5.0", Duration.ofSeconds(4)), server("survival", "2.5.0", Duration.ofSeconds(20)),
                server("sold-last-week", "1.0.0", Duration.ofHours(24)))));
    }

    @Test
    void aSilentServerIsAHintThatNamesItOnlyOnThePage() throws Exception {
        List<HealthResult> results = network(Duration.ZERO, server("lobby", "2.5.0", Duration.ofSeconds(90)),
                server("survival", "2.4.0", Duration.ofMinutes(125)), server("creative", "2.5.0", Duration.ofSeconds(31)));

        assertEquals(List.of("WARN doctor.network.silent", "WARN doctor.network.silent"), summary(results),
                "not this server itself, and the version of one that is off does not count");
        assertEquals(List.of(PrivateText.of("survival"), "2h"), results.getFirst().arguments());
        assertEquals(List.of(PrivateText.of("creative"), "31s"), results.get(1).arguments());
    }

    /** It crashed, was started again and is only called "server-25565" until the first player joins. */
    @Test
    void aRestartedServerDoesNotReportItself() throws Exception {
        ServerRow before = server("lobby", "2.5.0", Duration.ofMinutes(61));
        ServerRow survival = server("survival", "2.5.0", Duration.ofMinutes(5));

        assertEquals(List.of(PrivateText.of("survival"), "5m"),
                network(own("server-25565", false), Duration.ZERO, before, survival).getFirst().arguments());
        assertEquals(1, network(own("server-25565", false), Duration.ZERO, before, survival).size());
        assertEquals(2, network(own("hub", true), Duration.ZERO, before, survival).size(), "with a name of its own it is another one");
    }

    @Test
    void differentVersionsAndClocksAreHints() throws Exception {
        List<HealthResult> behind = network(Duration.ofSeconds(6), server("lobby", "2.5.0", Duration.ZERO),
                server("survival", "2.4.1", Duration.ofSeconds(3)));

        assertEquals(List.of("WARN doctor.network.versions", "WARN doctor.network.clock-behind"), summary(behind));
        assertEquals(List.of(new PrivateText("lobby 2.5.0, survival 2.4.1", "2.4.1, 2.5.0")), behind.getFirst().arguments());
        assertEquals(List.of(6L), behind.get(1).arguments());
        assertEquals(List.of("WARN doctor.network.clock-ahead"), summary(network(Duration.ofSeconds(-60))));
    }
}
