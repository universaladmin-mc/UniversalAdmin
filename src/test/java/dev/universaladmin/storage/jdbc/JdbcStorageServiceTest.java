package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zaxxer.hikari.HikariDataSource;
import dev.universaladmin.storage.DatabaseConfig;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JdbcStorageServiceTest {

    @Test
    void recognizesADatabaseThatRefusesAVerifiedEncryptedConnection() {
        assertTrue(JdbcStorageService.aboutEncryption(new RuntimeException("Failed to initialize pool",
                new SQLException("Trying to connect with ssl, but ssl not enabled in the server"))));
        assertTrue(JdbcStorageService.aboutEncryption(new RuntimeException(new SQLException("PKIX",
                new SSLHandshakeException("unable to find valid certification path")))));
        assertFalse(JdbcStorageService.aboutEncryption(new RuntimeException(
                new SQLException("Access denied for user 'universaladmin'@'localhost'"))));
    }

    /** It stores every character already, and does not know what a character set is. */
    @Test
    void leavesSqliteAsItIs(@TempDir Path dir) throws SQLException {
        JdbcStorageService storage = new JdbcStorageService(DatabaseConfig.sqlite("data.db"), dir, Logger.getAnonymousLogger());
        try (Connection connection = storage.dataSource().getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE punishments (reason VARCHAR(1024))");
            statement.execute("INSERT INTO punishments VALUES ('Fliegen \uD83D\uDC80')");
        }

        storage.storeEveryCharacter();

        assertTrue(storage.dataSource() instanceof HikariDataSource);
        try (Connection connection = storage.dataSource().getConnection();
                Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SELECT reason FROM punishments")) {
            result.next();
            assertEquals("Fliegen \uD83D\uDC80", result.getString(1));
        }
        storage.close();
    }
}
