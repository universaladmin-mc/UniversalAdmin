package dev.universaladmin.proxy;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.regex.Pattern;

/**
 * The login to MySQL 8 without SSL, by the same rule as on the servers: its
 * default method ({@code caching_sha2_password}) only takes the password over
 * SSL, or encrypted with a key the database server sends and nobody vouches
 * for. The driver asks for that key on the same machine, where nobody can sit
 * in between, and otherwise only with {@code database.trust-server-key}.
 */
final class MySqlLogin {

    /** What to do if the login failed because the driver would have needed the key. */
    static final String NEEDS_SERVER_KEY = "the database server only takes the password over a protected connection (the default since "
            + "MySQL 8) - set database.ssl: true in this config.yml, or database.trust-server-key: true if nobody else is on the "
            + "network between the proxy and the database";

    /** Names and addresses that never leave this machine. Not looked up: whoever answers for a name could say anything. */
    private static final Pattern SAME_MACHINE = Pattern.compile(
            "localhost|127(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}|\\[?(::1|(0+:){7}0*1)]?", Pattern.CASE_INSENSITIVE);
    private static final Pattern IPV6 = Pattern.compile("[0-9a-f]*:[0-9a-f]*:[0-9a-f:.]*", Pattern.CASE_INSENSITIVE);

    private MySqlLogin() {
    }

    static boolean isSameMachine(String host) {
        return SAME_MACHINE.matcher(host.trim()).matches();
    }

    static String url(ProxySettings settings) {
        String host = IPV6.matcher(settings.host()).matches() ? "[" + settings.host() + "]" : settings.host();
        String url = "jdbc:mariadb://" + host + ":" + settings.port() + "/" + settings.database()
                + "?sslMode=" + (settings.ssl() ? "trust" : "disable");
        return !settings.ssl() && (settings.trustServerKey() || isSameMachine(settings.host())) ? url + "&allowPublicKeyRetrieval=true" : url;
    }

    /**
     * Why the database could not be asked, for the log and the status command.
     * A pool that cannot log in only says that no connection was available; what
     * the database answered is behind that.
     */
    static String reason(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "S1009".equals(sql.getSQLState())
                    && String.valueOf(sql.getMessage()).contains("RSA public key is not available")) {
                return NEEDS_SERVER_KEY;
            }
        }
        return error instanceof SQLTransientConnectionException && error.getCause() instanceof SQLException answer
                ? answer.getMessage() : error.getMessage();
    }
}
