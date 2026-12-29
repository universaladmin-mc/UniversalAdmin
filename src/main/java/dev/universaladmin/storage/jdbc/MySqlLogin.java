package dev.universaladmin.storage.jdbc;

import dev.universaladmin.storage.DatabaseConfig;
import java.sql.SQLException;
import java.util.regex.Pattern;

/**
 * The login to MySQL 8 without SSL. Its default method
 * ({@code caching_sha2_password}) only takes the password over SSL, or
 * encrypted with a key the database server sends. Nobody vouches for that
 * key: whoever sits between two machines can send one of their own and read
 * the password with it. So the driver does not ask for it unless told to, and
 * the login fails.
 *
 * <p>UniversalAdmin asks for the key where nobody can sit in between, which is
 * on the same machine, and otherwise only if the server owner accepts the risk
 * ({@code database.trust-server-key}). The proxy plugins do the same in their
 * own {@code MySqlLogin}.
 */
public final class MySqlLogin {

    /** Names and addresses that never leave this machine. Not looked up: whoever answers for a name could say anything. */
    private static final Pattern SAME_MACHINE = Pattern.compile(
            "localhost|127(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}|\\[?(::1|(0+:){7}0*1)]?", Pattern.CASE_INSENSITIVE);
    private static final Pattern IPV6 = Pattern.compile("[0-9a-f]*:[0-9a-f]*:[0-9a-f:.]*", Pattern.CASE_INSENSITIVE);

    private MySqlLogin() {
    }

    public static boolean isSameMachine(String host) {
        return host != null && SAME_MACHINE.matcher(host.trim()).matches();
    }

    static String url(DatabaseConfig config) {
        // verify-full: encrypted, and the certificate must be valid for
        // this host - see docs/user/database.md#ssl.
        String url = "jdbc:mariadb://%s:%d/%s?sslMode=%s".formatted(
                inUrl(config.host()), config.port(), config.database(), config.ssl() ? "verify-full" : "disable");
        return !config.ssl() && (config.trustServerKey() || isSameMachine(config.host())) ? url + "&allowPublicKeyRetrieval=true" : url;
    }

    /** An IPv6 address has colons of its own and needs brackets in front of the port. */
    private static String inUrl(String host) {
        return host != null && IPV6.matcher(host).matches() ? "[" + host + "]" : host;
    }

    /**
     * Whether the login failed because the driver would have needed the key.
     * That happens before the database looks at the password, so it says
     * nothing about whether that one is right. The driver uses the same SQL
     * state for other errors of this login, too.
     */
    public static boolean needsServerKey(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "S1009".equals(sql.getSQLState())
                    && String.valueOf(sql.getMessage()).contains("RSA public key is not available")) {
                return true;
            }
        }
        return false;
    }
}
