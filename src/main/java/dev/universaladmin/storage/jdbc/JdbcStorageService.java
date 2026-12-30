package dev.universaladmin.storage.jdbc;

import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.DatabaseHealth;
import dev.universaladmin.storage.DatabaseOutage;
import dev.universaladmin.storage.DatabaseType;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.StorageException;
import dev.universaladmin.storage.StorageService;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.net.ssl.SSLException;
import javax.sql.DataSource;

/**
 * The HikariCP-backed {@link StorageService}: owns the plugin's pooled
 * {@link DataSource} and {@link MigrationRunner}. One instance lives on
 * {@link dev.universaladmin.core.UniversalAdmin}.
 *
 * <h2 id="health">Health</h2>
 *
 * The constructor creates the connection pool and runs one validation query
 * against it, tracking the result as a {@link DatabaseHealth} (see
 * {@link #health()}). Storage is a <b>critical</b> bootstrap component (see
 * docs/architecture/modules.md): if the database is completely unavailable
 * - a bad SQLite path, an unreachable MySQL/MariaDB host - this constructor
 * throws, {@link dev.universaladmin.bootstrap.UniversalAdminPlugin} logs it
 * with full context and disables the whole plugin. UniversalAdmin does not
 * attempt to run in a degraded, storage-less mode: every built-in module
 * assumes a working database, and a plugin that appears to start while
 * silently unable to persist anything is worse than one that refuses to
 * start. This tracked state is a startup/shutdown snapshot, not a
 * continuously-updated live probe - a DB outage that starts mid-session
 * (e.g. a remote MySQL server going down) is not reflected here. The log
 * tells about that, see {@link #outage()}.
 */
public final class JdbcStorageService implements StorageService {

    /** How long {@link Connection#isValid(int)} may take before the pool is considered unreachable. */
    private static final int VALIDATION_TIMEOUT_SECONDS = 5;

    private final DataSource pool;
    private final WatchedDataSource watched;
    private final DataSource dataSource;
    private final DatabaseType type;
    private final Logger logger;
    private final MigrationRunner migrationRunner;
    private final DatabaseOutage outage;
    private final Runnable poolLogEnd;
    private final AtomicReference<DatabaseHealth> health = new AtomicReference<>(DatabaseHealth.DISCONNECTED);

    public JdbcStorageService(DatabaseConfig config, Path dataFolder, Logger logger) {
        this.type = config.type();
        this.logger = logger;
        this.outage = new DatabaseOutage(logger);
        health.set(DatabaseHealth.CONNECTING);
        DataSource created = null;
        try {
            created = DataSourceFactory.create(config, dataFolder);
            validate(created);
            health.set(DatabaseHealth.READY);
        } catch (RuntimeException e) {
            health.set(DatabaseHealth.FAILED);
            closePool(created);
            if (config.type() == DatabaseType.MYSQL && config.ssl() && aboutEncryption(e)) {
                logger.severe("The database refused an encrypted connection with a verified certificate (database.ssl: true "
                        + "in config.yml). If the database server has no certificate or a self-signed one - most do, unless "
                        + "someone set it up - use database.ssl: false. See docs/user/database.md.");
            }
            if (MySqlLogin.needsServerKey(e)) {
                logger.severe("The database server at " + config.host() + " only takes the password over a protected connection "
                        + "(caching_sha2_password, the default since MySQL 8), but database.ssl is false in config.yml. With a "
                        + "certificate on the database server, set database.ssl: true. Otherwise set database.trust-server-key: true, "
                        + "but only if nobody else is on the network between this server and the database: they could read the "
                        + "password. See docs/user/database.md.");
            }
            throw e;
        }
        this.pool = created;
        this.watched = new WatchedDataSource(created, () -> DataSourceFactory.exhausted(pool), outage);
        this.dataSource = type == DatabaseType.MYSQL ? new StorableTextDataSource(watched) : watched;
        this.migrationRunner = new MigrationRunner(dataSource, logger);
        this.poolLogEnd = quietPool();
    }

    /** @return what takes the filter away again */
    private Runnable quietPool() {
        try {
            return PoolLog.install(outage, logger)::close;
        } catch (LinkageError | RuntimeException e) {
            // Only the messages of the pool are more than they need to be then.
            logger.log(Level.FINE, "The log of the connection pool stays as it is", e);
            return () -> { };
        }
    }

    /** Whether {@code error} is about {@code database.ssl}, as far as the driver tells. */
    static boolean aboutEncryption(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            String message = String.valueOf(cause.getMessage()).toLowerCase(Locale.ROOT);
            if (cause instanceof GeneralSecurityException || cause instanceof SSLException
                    || message.contains("ssl") || message.contains("certificat")) {
                return true;
            }
        }
        return false;
    }

    /** A pool nobody will use: without this its threads would keep trying to connect until the server stops. */
    private static void closePool(DataSource dataSource) {
        if (dataSource instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception ignored) {
                // The reason it is not used is reported by the caller.
            }
        }
    }

    private static void validate(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(VALIDATION_TIMEOUT_SECONDS)) {
                throw new StorageException("Database connection did not pass validation", null);
            }
        } catch (SQLException e) {
            throw new StorageException("Failed to validate the database connection", e);
        }
    }

    @Override
    public DataSource dataSource() {
        return dataSource;
    }

    @Override
    public DatabaseType type() {
        return type;
    }

    @Override
    public MigrationRunner migrations() {
        return migrationRunner;
    }

    /**
     * Makes sure that UniversalAdmin's tables store every character
     * (MySQL/MariaDB; SQLite always does). To be called once at the start,
     * after the migrations and before a module writes something: tables that
     * were just created get their character set here, older ones are
     * converted - see {@link Utf8mb4Tables}. Blocking, never throws.
     */
    public void storeEveryCharacter() {
        if (dataSource instanceof StorableTextDataSource storable) {
            storable.refusing(new Utf8mb4Tables(pool, logger).convert());
        }
    }

    /** Whether the database answers while the server runs - what the log says about it. */
    public DatabaseOutage outage() {
        return outage;
    }

    /** Whether the database gives no connection right now - known a few seconds before the log says so. */
    public boolean silent() {
        return watched.silent();
    }

    /** See the class-level "Health" section above. */
    @Override
    public DatabaseHealth health() {
        return health.get();
    }

    /** Closes the underlying connection pool. Called once from plugin disable. */
    public void close() {
        if (pool instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception e) {
                throw new IllegalStateException("Failed to close data source", e);
            } finally {
                health.set(DatabaseHealth.DISCONNECTED);
                poolLogEnd.run();
            }
        }
    }
}
