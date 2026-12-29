package dev.universaladmin.proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.SQLInvalidAuthorizationSpecException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** The login to MySQL 8 without SSL, with the real driver and pool. */
class MySqlLoginTest {

    private final List<String> warnings = new ArrayList<>();

    private ProxyChecks checks(String host, int port, boolean trustServerKey) {
        return new ProxyChecks(settings(host, port, false, trustServerKey), new ProxyLog() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
                warnings.add(message);
            }
        });
    }

    private static ProxySettings settings(String host, int port, boolean ssl, boolean trustServerKey) {
        return new ProxySettings(host, port, "ua", "ua", "a-real-password", ssl, trustServerKey, 1, true, true, "Banned: <reason>",
                "Banned: <reason> until <expires>", "no reason", "", "", "yyyy-MM-dd HH:mm", false, "", "", "", false, "", "", true);
    }

    @Test
    void aDatabaseOnAnotherMachineIsNotAskedForItsKeyAndTheLogSaysWhatToDo() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            List<Integer> asked = new ArrayList<>();
            Thread.ofVirtual().start(() -> wantThePassword(server, asked));
            // 127.1 leads here, but the proxy cannot know that.
            ProxyChecks checks = checks("127.1", server.getLocalPort(), false);
            HikariConfig config = checks.pool();
            config.setConnectionTimeout(500);
            try (HikariDataSource pool = new HikariDataSource(config)) {
                checks.use(pool);
                checks.check(UUID.randomUUID(), "Steve", "10.0.0.1");
            }

            assertEquals(2, warnings.size(), warnings.toString());
            assertEquals("Ban check cannot log in: " + MySqlLogin.NEEDS_SERVER_KEY + ".", warnings.getFirst());
            assertEquals("Ban check for Steve failed: " + MySqlLogin.NEEDS_SERVER_KEY
                    + " - letting them in, the servers check again on join.", warnings.getLast());
            assertTrue(PlainTextComponentSerializer.plainText().serialize(checks.status("UniversalAdmin")).contains("database.trust-server-key: true"));
            assertEquals(List.of(), asked);
        }
    }

    /** The login of MySQL 8 up to where it wants the password itself; {@code asked} gets what the driver answers to that. */
    private static void wantThePassword(ServerSocket server, List<Integer> asked) {
        byte[] seed = "0123456789abcdefghij".getBytes(StandardCharsets.US_ASCII);
        byte[] method = "caching_sha2_password\0".getBytes(StandardCharsets.US_ASCII);
        while (!server.isClosed()) {
            try (Socket client = server.accept()) {
                ByteArrayOutputStream greeting = new ByteArrayOutputStream();
                greeting.write(10);
                greeting.write("8.0.40\0".getBytes(StandardCharsets.US_ASCII));
                greeting.write(new byte[] {1, 0, 0, 0});
                greeting.write(seed, 0, 8);
                greeting.write(new byte[] {0, (byte) 0x0f, (byte) 0xa2, 45, 2, 0, (byte) 0x08, 0, 21});
                greeting.write(new byte[10]);
                greeting.write(seed, 8, 12);
                greeting.write(0);
                greeting.write(method);
                send(client, 0, greeting.toByteArray());
                receive(client);
                ByteArrayOutputStream change = new ByteArrayOutputStream();
                change.write(0xfe);
                change.write(method);
                change.write(seed);
                change.write(0);
                send(client, 2, change.toByteArray());
                receive(client);
                send(client, 4, new byte[] {1, 4});
                asked.add(receive(client));
            } catch (IOException e) {
                // The driver hung up.
            }
        }
    }

    private static void send(Socket client, int sequence, byte[] body) throws IOException {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        packet.write(new byte[] {(byte) body.length, (byte) (body.length >> 8), 0, (byte) sequence});
        packet.write(body);
        client.getOutputStream().write(packet.toByteArray());
    }

    private static int receive(Socket client) throws IOException {
        byte[] head = client.getInputStream().readNBytes(4);
        if (head.length < 4) {
            throw new IOException("hung up");
        }
        return client.getInputStream().readNBytes((head[0] & 0xff) | (head[1] & 0xff) << 8)[0];
    }

    @Test
    void theKeyIsOnlyUsedWhereNobodyIsInBetweenOrWhereTheOwnerSaysSo() {
        assertEquals("jdbc:mariadb://localhost:3306/ua?sslMode=disable&allowPublicKeyRetrieval=true",
                MySqlLogin.url(settings("localhost", 3306, false, false)));
        assertEquals("jdbc:mariadb://[::1]:3306/ua?sslMode=disable&allowPublicKeyRetrieval=true",
                MySqlLogin.url(settings("::1", 3306, false, false)));
        assertEquals("jdbc:mariadb://db:3306/ua?sslMode=disable", MySqlLogin.url(settings("db", 3306, false, false)));
        assertEquals("jdbc:mariadb://db:3306/ua?sslMode=disable&allowPublicKeyRetrieval=true", MySqlLogin.url(settings("db", 3306, false, true)));
        assertEquals("jdbc:mariadb://db:3306/ua?sslMode=trust", MySqlLogin.url(settings("db", 3306, true, true)));
        assertFalse(MySqlLogin.isSameMachine("127.0.0.1.example.com"));
    }

    @Test
    void otherErrorsAreShownAsTheyAre() {
        assertEquals("Access denied", MySqlLogin.reason(new SQLException("Access denied", "28000")));
    }

    @Test
    void whatTheDatabaseAnsweredCountsAndNotThatThePoolHasNoConnection() {
        SQLException denied = new SQLInvalidAuthorizationSpecException("Access denied for user 'ua'@'localhost'", "28000");
        String waited = "pool - Connection is not available, request timed out after 5017ms";

        assertEquals("Access denied for user 'ua'@'localhost'", MySqlLogin.reason(new SQLTransientConnectionException(waited, "28000", denied)));
        assertEquals(waited, MySqlLogin.reason(new SQLTransientConnectionException(waited)));
    }
}
