package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.zaxxer.hikari.HikariConfig;
import dev.universaladmin.storage.DatabaseConfig;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.mariadb.jdbc.Configuration;

class DataSourceFactoryTest {

    private static final DatabaseConfig MYSQL = DatabaseConfig.mysql("10.0.0.5", 3306, "ua", "ua", "", false, 10);

    /** Staff wait that long for "it did not work" during an outage. */
    @Test
    void nobodyWaitsHalfAMinuteForADatabaseServerThatIsGone() {
        assertEquals(10_000, DataSourceFactory.pool(MYSQL, Path.of(".")).getConnectionTimeout());
    }

    /** One connection for everybody: a long write must not make the others fail. */
    @Test
    void whoWaitsForTheOnlyConnectionToAFileHasMoreTime() {
        assertEquals(30_000, DataSourceFactory.pool(DatabaseConfig.sqlite("data.db"), Path.of(".")).getConnectionTimeout());
    }

    /** Without a time of its own the driver takes the pool's - and the start gives up on a slow database server earlier. */
    @Test
    void theStartHasAsMuchTimeToConnectAsBefore() throws Exception {
        HikariConfig pool = DataSourceFactory.pool(MYSQL, Path.of("."));
        int before = DriverManager.getLoginTimeout();
        try {
            DriverManager.setLoginTimeout((int) (pool.getConnectionTimeout() / 1000));
            assertEquals(30_000, Configuration.parse(pool.getJdbcUrl(), pool.getDataSourceProperties()).connectTimeout());
        } finally {
            DriverManager.setLoginTimeout(before);
        }
    }
}
