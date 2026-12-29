package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.DatabaseType;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** With the real driver, so that a new version of it that words this error differently is noticed here. */
class MySqlLoginTest {

    /** Leads here, but the plugin cannot know that: any other name for this machine could be another one tomorrow. */
    private static final String ANOTHER_MACHINE = "127.1";

    private final List<String> log = new ArrayList<>();
    private final Logger logger = Logger.getAnonymousLogger();
    private MySql8Server server;

    @BeforeEach
    void setUp() throws Exception {
        server = new MySql8Server();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord entry) {
                log.add(entry.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    @AfterEach
    void tearDown() throws Exception {
        server.close();
    }

    private RuntimeException refused(String host, boolean trustServerKey) {
        DatabaseConfig config = new DatabaseConfig(DatabaseType.MYSQL, null, host, server.port(), "universaladmin", "universaladmin",
                "a-real-password", false, trustServerKey, 1);
        return assertThrows(RuntimeException.class, () -> new JdbcStorageService(config, Path.of("."), logger));
    }

    @Test
    void onTheSameMachineThePasswordArrives() {
        RuntimeException refused = refused("127.0.0.1", false);

        assertEquals("a-real-password", server.password());
        assertFalse(MySqlLogin.needsServerKey(refused), "a wrong password is something else");
        assertEquals(List.of(), log);
    }

    @Test
    void anotherMachineDoesNotGetItAndTheLogSaysWhatToDo() {
        RuntimeException refused = refused(ANOTHER_MACHINE, false);

        assertNull(server.password());
        assertTrue(MySqlLogin.needsServerKey(refused), refused.toString());
        assertEquals(1, log.size(), log.toString());
        assertTrue(log.getFirst().contains("database.ssl: true") && log.getFirst().contains("database.trust-server-key: true"), log.getFirst());
        assertFalse(log.getFirst().contains("a-real-password"));
    }

    @Test
    void anotherMachineGetsItIfTheOwnerSaysSo() {
        refused(ANOTHER_MACHINE, true);

        assertEquals("a-real-password", server.password());
        assertEquals(List.of(), log);
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "LOCALHOST", "127.0.0.1", "127.255.0.42", "::1", "[::1]", "0:0:0:0:0:0:0:1"})
    void whatNeverLeavesTheMachine(String host) {
        assertTrue(MySqlLogin.isSameMachine(host));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "db", "localhost.example.com", "127.0.0.1.example.com", "127.0.0.256", "128.0.0.1", "10.127.0.1", "172.18.0.1",
            "::2", "2001:db8::1", "localhost:3306,db.example.com"})
    void everythingElseCouldBeAnotherMachine(String host) {
        assertFalse(MySqlLogin.isSameMachine(host));
    }

    @Test
    void theAddressForTheDriver() {
        assertEquals("jdbc:mariadb://localhost:3306/ua?sslMode=disable&allowPublicKeyRetrieval=true", url("localhost", false, false));
        assertEquals("jdbc:mariadb://[::1]:3306/ua?sslMode=disable&allowPublicKeyRetrieval=true", url("::1", false, false));
        assertEquals("jdbc:mariadb://db:3306/ua?sslMode=disable", url("db", false, false));
        assertEquals("jdbc:mariadb://[2001:db8::1]:3306/ua?sslMode=disable&allowPublicKeyRetrieval=true", url("2001:db8::1", false, true));
        assertEquals("jdbc:mariadb://db1:3307,db2:3306/ua?sslMode=disable", url("db1:3307,db2", false, false));
        // With SSL the password needs no key.
        assertEquals("jdbc:mariadb://localhost:3306/ua?sslMode=verify-full", url("localhost", true, true));
    }

    private static String url(String host, boolean ssl, boolean trustServerKey) {
        return MySqlLogin.url(new DatabaseConfig(DatabaseType.MYSQL, null, host, 3306, "ua", "ua", "", ssl, trustServerKey, 1));
    }

    @Test
    void otherErrorsAreNotAboutTheKey() {
        assertFalse(MySqlLogin.needsServerKey(new RuntimeException(new SQLException("Access denied for user 'ua'@'db'", "28000"))));
        assertFalse(MySqlLogin.needsServerKey(new SQLException(
                "Protocol exchange error. Expect login success or RSA login request message", "S1009")));
    }
}
