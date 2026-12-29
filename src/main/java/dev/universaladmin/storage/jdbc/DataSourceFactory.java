package dev.universaladmin.storage.jdbc;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.universaladmin.storage.DatabaseConfig;
import java.nio.file.Path;
import java.time.Duration;
import javax.sql.DataSource;

/**
 * The only class in the codebase that knows how to turn a {@link DatabaseConfig}
 * into a pooled JDBC {@link DataSource}. Everything above this (repositories,
 * services, migrations) depends on {@code DataSource}/{@code Connection}
 * only, never on Hikari or a specific driver directly.
 */
public final class DataSourceFactory {

    /** How long somebody waits to hear that the database server gives no connection - staff who just typed {@code /warn}. */
    private static final Duration CONNECTION_TIMEOUT = Duration.ofSeconds(10);
    /** How long one attempt to connect may take. The start of the plugin has only one. */
    private static final Duration CONNECT_ATTEMPT = Duration.ofSeconds(30);

    private DataSourceFactory() {
    }

    public static DataSource create(DatabaseConfig config, Path dataFolder) {
        return new HikariDataSource(pool(config, dataFolder));
    }

    static HikariConfig pool(DatabaseConfig config, Path dataFolder) {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setPoolName("universaladmin-pool");

        switch (config.type()) {
            case SQLITE -> {
                Path databaseFile = dataFolder.resolve(config.sqliteFileName());
                // Pragmas set via query parameters (sqlite-jdbc maps them onto
                // SQLiteConfig): WAL lets future readers run without blocking
                // on the single writer's file lock; synchronous=NORMAL is the
                // documented safe pairing with WAL (fsync at checkpoints, not
                // every commit); foreign_keys is off by default in SQLite and
                // must be turned on explicitly per connection; busy_timeout
                // avoids an immediate "database is locked" error if something
                // outside the pool (e.g. a backup tool) briefly holds the file
                // lock. See docs/architecture/storage.md#health.
                hikariConfig.setJdbcUrl("jdbc:sqlite:%s?journal_mode=WAL&synchronous=NORMAL&foreign_keys=on&busy_timeout=5000"
                        .formatted(databaseFile.toAbsolutePath()));
                hikariConfig.setDriverClassName("org.sqlite.JDBC");
                // SQLite has no real concept of concurrent writers; keep the pool
                // to a single connection to avoid "database is locked" errors.
                // Everybody waits for this one, also while it writes for long:
                // the 30 seconds HikariCP waits by default stay.
                hikariConfig.setMaximumPoolSize(1);
            }
            case MYSQL -> {
                hikariConfig.setJdbcUrl(MySqlLogin.url(config));
                hikariConfig.setDriverClassName("org.mariadb.jdbc.Driver");
                hikariConfig.setUsername(config.username());
                hikariConfig.setPassword(config.password());
                hikariConfig.setMaximumPoolSize(Math.max(1, config.poolSize()));
                hikariConfig.setConnectionTimeout(CONNECTION_TIMEOUT.toMillis());
                // Said here, or the driver takes the pool's time-out for it.
                hikariConfig.addDataSourceProperty("connectTimeout", Long.toString(CONNECT_ATTEMPT.toMillis()));
            }
        }

        return hikariConfig;
    }

    /** Whether every connection {@code pool} may have is in use right now - then it has none to give, but the database is there. */
    static boolean exhausted(DataSource pool) {
        return pool instanceof HikariDataSource hikari
                && hikari.getHikariPoolMXBean().getActiveConnections() >= hikari.getMaximumPoolSize();
    }
}
