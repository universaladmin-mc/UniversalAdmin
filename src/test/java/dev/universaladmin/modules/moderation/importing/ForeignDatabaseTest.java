package dev.universaladmin.modules.moderation.importing;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.universaladmin.storage.jdbc.MySql8Server;
import org.junit.jupiter.api.Test;

/** The login to a MySQL 8 database that has not seen the old plugin since it was started. */
class ForeignDatabaseTest {

    @Test
    void onTheSameMachineThePasswordArrives() throws Exception {
        try (MySql8Server server = new MySql8Server()) {
            ImportException refused = refused(server, "127.0.0.1");

            assertEquals("old-password", server.password());
            assertEquals("moderation.import.error.connect", refused.messageKey().value());
        }
    }

    @Test
    void anotherMachineDoesNotGetItAndTheAnswerSaysWhatToDo() throws Exception {
        try (MySql8Server server = new MySql8Server()) {
            ImportException refused = refused(server, "127.1");

            assertNull(server.password());
            assertEquals("moderation.import.error.server-key", refused.messageKey().value());
            assertArrayEquals(new Object[] {"LiteBans", "127.1"}, refused.messageArgs());
        }
    }

    private static ImportException refused(MySql8Server server, String host) {
        return assertThrows(ImportException.class,
                () -> ForeignDatabase.mysql("LiteBans", host, server.port(), "litebans", "litebans", "old-password"));
    }
}
