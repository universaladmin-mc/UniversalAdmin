package dev.universaladmin.telemetry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Persistence of the installation id against a real (temporary) data folder -
 * the same "use the real thing where a fake would prove less" approach the
 * migration tests take (see docs/development/testing.md).
 */
class InstallationIdentityStoreTest {

    private static final Logger LOGGER = Logger.getLogger("telemetry-test");

    @Test
    void generatesAndPersistsAnIdentityOnFirstUse(@TempDir Path dataFolder) throws IOException {
        InstallationIdentity created = new InstallationIdentityStore(dataFolder, LOGGER).loadOrCreate();

        Path file = dataFolder.resolve(InstallationIdentityStore.FILE_NAME);
        assertTrue(Files.isRegularFile(file), "the id file should have been written");
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains(created.value()));
    }

    @Test
    void returnsTheSameIdentityOnEveryLaterStart(@TempDir Path dataFolder) {
        InstallationIdentity first = new InstallationIdentityStore(dataFolder, LOGGER).loadOrCreate();
        InstallationIdentity second = new InstallationIdentityStore(dataFolder, LOGGER).loadOrCreate();
        InstallationIdentity third = new InstallationIdentityStore(dataFolder, LOGGER).loadOrCreate();

        assertEquals(first, second);
        assertEquals(first, third);
    }

    @Test
    void createsTheDataFolderIfItDoesNotExistYet(@TempDir Path parent) {
        Path dataFolder = parent.resolve("UniversalAdmin");

        InstallationIdentity identity = new InstallationIdentityStore(dataFolder, LOGGER).loadOrCreate();

        assertTrue(Files.isRegularFile(dataFolder.resolve(InstallationIdentityStore.FILE_NAME)));
        assertEquals(32, identity.value().length());
    }

    @Test
    void replacesAnUnreadableOrInvalidStoredValueInsteadOfFailing(@TempDir Path dataFolder) throws IOException {
        Path file = dataFolder.resolve(InstallationIdentityStore.FILE_NAME);
        Files.writeString(file, InstallationIdentityStore.KEY + ": \"nonsense\"\n", StandardCharsets.UTF_8);

        InstallationIdentity identity = new InstallationIdentityStore(dataFolder, LOGGER).loadOrCreate();

        assertTrue(identity.value().matches("[0-9a-f]{32}"));
        assertTrue(Files.readString(file, StandardCharsets.UTF_8).contains(identity.value()));
    }

    /** The file of an installation from before 2.6 keeps the id it has. */
    @Test
    void anExtensionGetsAnIdOfItsOwnNextToTheOneThatIsThere(@TempDir Path dataFolder) throws IOException {
        InstallationIdentity universalAdmin = InstallationIdentity.generate();
        Files.writeString(dataFolder.resolve(InstallationIdentityStore.FILE_NAME),
                InstallationIdentityStore.KEY + ": " + universalAdmin.value() + "\n", StandardCharsets.UTF_8);

        InstallationIdentity tab = new InstallationIdentityStore(dataFolder, LOGGER).loadOrCreate("universaladmin-tab");

        assertNotEquals(universalAdmin, tab);
        InstallationIdentityStore later = new InstallationIdentityStore(dataFolder, LOGGER);
        assertEquals(universalAdmin, later.loadOrCreate());
        assertEquals(tab, later.loadOrCreate("universaladmin-tab"));
    }

    /** The id of the next extension was all that was left in the file. */
    @Test
    void aFileThatIsDamagedWhileTheServerRunsKeepsTheIdsInUse(@TempDir Path dataFolder) throws IOException {
        Path file = dataFolder.resolve(InstallationIdentityStore.FILE_NAME);
        InstallationIdentityStore store = new InstallationIdentityStore(dataFolder, LOGGER);
        InstallationIdentity universalAdmin = store.loadOrCreate();
        InstallationIdentity tab = store.loadOrCreate("universaladmin-tab");
        Files.writeString(file, "installation-id: \"abc\n  x: [", StandardCharsets.UTF_8);

        InstallationIdentity vault = store.loadOrCreate("universaladmin-vault");

        InstallationIdentityStore later = new InstallationIdentityStore(dataFolder, LOGGER);
        assertEquals(universalAdmin, later.loadOrCreate());
        assertEquals(tab, later.loadOrCreate("universaladmin-tab"));
        assertEquals(vault, later.loadOrCreate("universaladmin-vault"));
        try (Stream<Path> files = Files.list(dataFolder)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    /** Otherwise the backend would count a new server with every heartbeat. */
    @Test
    void anIdThatCannotBeWrittenStaysTheSameUntilTheRestart(@TempDir Path parent) throws IOException {
        Path notAFolder = Files.writeString(parent.resolve("UniversalAdmin"), "");
        InstallationIdentityStore store = new InstallationIdentityStore(notAFolder, LOGGER);

        assertEquals(store.loadOrCreate("universaladmin-tab"), store.loadOrCreate("universaladmin-tab"));
    }

    @Test
    void twoSeparateInstallationsGetSeparateIdentities(@TempDir Path parent) {
        InstallationIdentity one = new InstallationIdentityStore(parent.resolve("server-one"), LOGGER).loadOrCreate();
        InstallationIdentity two = new InstallationIdentityStore(parent.resolve("server-two"), LOGGER).loadOrCreate();

        assertNotEquals(one, two);
    }
}
