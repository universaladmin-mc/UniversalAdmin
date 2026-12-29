package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.Test;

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
}
