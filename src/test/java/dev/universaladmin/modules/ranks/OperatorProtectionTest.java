package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.config.ConfigMigrationRunner;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.YamlSettingsService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Operators are protected on a new server and not after an update, from the
 * {@code config.yml} up to the guard: updates install themselves, and an owner
 * without OP could otherwise suddenly not ban an operator any more.
 */
class OperatorProtectionTest {

    private static final String OLD_FILE = "config-version: 3\nnick:\n  restore-on-rejoin: false\n";

    @TempDir
    Path directory;

    private final UUID owner = UUID.randomUUID();
    private final UUID operator = UUID.randomUUID();
    private final List<String> console = new ArrayList<>();
    private Path path;
    private ConfigFile file;
    private YamlSettingsService settings;

    @BeforeEach
    void setUp() {
        path = directory.resolve("config.yml");
    }

    private void start() {
        console.clear();
        Logger logger = Logger.getAnonymousLogger();
        logger.setFilter(record -> {
            console.add(record.getMessage());
            return false;
        });
        file = new ConfigFile(path, OperatorProtectionTest::bundled, ConfigMigrationRunner.withBuiltInMigrations(logger), logger);
        file.load();
        SettingRegistry registry = new SettingRegistry();
        RanksSettings.all().forEach(registry::register);
        settings = new YamlSettingsService(registry, file, logger);
    }

    private static YamlConfiguration bundled() {
        YamlConfiguration config = new YamlConfiguration();
        try (InputStream in = OperatorProtectionTest.class.getResourceAsStream("/config.yml")) {
            config.loadFromString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException(e);
        }
        return config;
    }

    /** Whether somebody with every permission of the plugin, but neither OP nor a rank, may ban an operator. */
    private boolean ownerWithoutOpMayBan() {
        return mayBan(Standing.NONE);
    }

    private boolean mayBan(Standing own) {
        FakeServer server = new FakeServer(null);
        StaffRepository repository = mock(StaffRepository.class);
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of()));
        StaffDirectory staff = new StaffDirectory(repository, server, server.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        staff.load();
        server.online.put(owner, own);
        server.online.put(operator, Standing.OPERATOR);
        Actor actor = Actor.player(owner, "Owner", node -> node.value().startsWith("universaladmin."));
        return new RankGuard(staff, settings, server.network, Optional::empty)
                .check(new ActionContext(actor, Source.COMMAND), ActionId.core("moderation.ban"), ActionTarget.player(operator, "Rogue"))
                .isEmpty();
    }

    @Test
    void aNewServerProtectsOperators() {
        start();

        assertFalse(ownerWithoutOpMayBan());
        assertTrue(mayBan(Standing.OWNER));
        assertEquals(List.of(), console.stream().filter(line -> line.contains("protect-operators")).toList());

        start();
        assertFalse(ownerWithoutOpMayBan(), "after a restart");
    }

    @Test
    void anUpdateLeavesItOffAndSaysHowToSwitchItOn() throws IOException {
        Files.writeString(path, OLD_FILE);

        start();

        assertTrue(ownerWithoutOpMayBan());
        String written = Files.readString(path);
        assertTrue(written.contains("  protect-operators: false"), written);
        assertTrue(written.contains("# On for a new server."), written);
        assertEquals(1, console.stream().filter(line -> line.contains("ranks.protect-operators: true") && line.contains("uarank.owner")).count(),
                console::toString);

        start();
        assertTrue(ownerWithoutOpMayBan(), "after a restart");
        assertEquals(List.of(), console, "said once");
    }

    /**
     * The schedule came with 2.4, the way to the places with the most entities with 2.5: admins have both on a new
     * server, and elsewhere once the owner wants it.
     */
    @Test
    void anUpdateGivesNoRankAnotherRight() throws IOException {
        start();
        assertTrue(adminsMayPlan());
        assertTrue(adminsMay("universaladmin.performance.teleport"));

        Files.writeString(path, OLD_FILE);
        start();
        assertFalse(adminsMayPlan());
        assertEquals(1, console.stream().filter(line -> line.contains("ranks.rights-version: \"" + RankRights.NEWEST + "\"")).count(), console::toString);

        // Without the quotes it is a number.
        for (String typed : List.of("\"2.4\"", "2.4")) {
            Files.writeString(path, OLD_FILE + "ranks:\n  rights-version: " + typed + "\n");
            start();
            assertTrue(adminsMayPlan(), typed);
            assertFalse(adminsMay("universaladmin.performance.teleport"), typed);
        }
        Files.writeString(path, OLD_FILE + "ranks:\n  rights-version: \"2.5\"\n");
        start();
        assertTrue(adminsMay("universaladmin.performance.teleport"));
        Files.writeString(path, OLD_FILE + "ranks:\n  rights-version: newest\n");
        start();
        assertFalse(adminsMayPlan(), "a value nobody can read gives nothing away");
    }

    private boolean adminsMayPlan() {
        return adminsMay("universaladmin.schedule.manage");
    }

    private boolean adminsMay(String permission) {
        PluginManager plugins = mock(PluginManager.class);
        List<Permission> registered = new ArrayList<>();
        doAnswer(call -> registered.add(call.getArgument(0))).when(plugins).addPermission(any());
        new RankNodes(plugins, RanksSettings.rightsVersion(settings)).register(List.of());
        return registered.stream().filter(rank -> rank.getName().equals("uarank.admin")).findFirst().orElseThrow()
                .getChildren().containsKey(permission);
    }

    @Test
    void onceSwitchedOnItStaysOn() throws IOException {
        Files.writeString(path, OLD_FILE);
        start();
        Files.writeString(path, Files.readString(path).replace("protect-operators: false", "protect-operators: true"));

        file.reload();
        settings.reload();
        assertFalse(ownerWithoutOpMayBan(), "/admin reload is enough");

        start();
        assertFalse(ownerWithoutOpMayBan(), "after a restart");
    }

    /** The time between the update and the completed file, however long it takes until it can be written. */
    @Test
    void aFileThatCannotBeWrittenMeansOff() throws IOException {
        Files.writeString(path, OLD_FILE);
        assertTrue(path.toFile().setWritable(false));
        try {
            start();
            assertTrue(ownerWithoutOpMayBan());
        } finally {
            path.toFile().setWritable(true);
        }
    }

    @Test
    void aFileThatCannotBeReadMeansOff() throws IOException {
        String broken = "nick:\n  a: 1\n\tb: 2\n";
        Files.writeString(path, broken);
        start();
        assertTrue(ownerWithoutOpMayBan(), "nothing is known about this server but that it is no new one");

        Files.writeString(directory.resolve("config-last-good.yml"), OLD_FILE);
        start();
        assertTrue(ownerWithoutOpMayBan(), "with the settings from before the update");
        assertEquals(broken, Files.readString(path));
    }

    @Test
    void aValueNobodyUnderstandsMeansOff() throws IOException {
        Files.writeString(path, OLD_FILE + "ranks:\n  protect-operators: nein\n");

        start();

        assertTrue(ownerWithoutOpMayBan());
        assertTrue(console.stream().anyMatch(line -> line.contains("ranks.protect-operators") && line.endsWith("Using false until this is corrected.")),
                console::toString);
    }

    /** A removed line would be added again with the value for an update. */
    @Test
    void backToTheDefaultIsWrittenDown() throws IOException {
        Files.writeString(path, OLD_FILE);
        start();

        settings.reset("ranks.protect-operators");

        assertFalse(ownerWithoutOpMayBan());
        start();
        assertFalse(ownerWithoutOpMayBan(), "after a restart");
    }

    /** Ranks protect without the option: only being an operator does not. */
    @Test
    void ranksCountEitherWay() throws IOException {
        Files.writeString(path, OLD_FILE);
        start();

        assertTrue(mayBan(Standing.HELPER));
        assertTrue(mayBan(Standing.OPERATOR));
        assertTrue(mayBan(Standing.OWNER));
    }
}
