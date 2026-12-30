# Storage

## Repository Pattern

Every bit of persistence goes through a `Repository<T, ID>`
([`src/main/java/dev/universaladmin/storage/Repository.java`](../../api/src/main/java/dev/universaladmin/storage/Repository.java)):

```java
public interface Repository<T, ID> {
    CompletableFuture<Optional<T>> findById(ID id);
    CompletableFuture<List<T>> findAll();
    CompletableFuture<T> save(T entity);
    CompletableFuture<Void> deleteById(ID id);
}
```

Services and actions only know this interface (or a module-specific
extension of it, e.g. `AuditEventRepository.recent(int)`). SQL,
`Connection`, `PreparedStatement` exist exclusively in `*Repository`
implementations, usually in a `jdbc` subpackage next to the interface
(`storage.jdbc`, `audit.jdbc`, `modules.players.jdbc`).

Every method is async (`CompletableFuture`) - see
[threading.md](threading.md) for why.

## Database Configuration

The default is SQLite (`plugins/UniversalAdmin/data.db`), MySQL/MariaDB can
be enabled via `config.yml`:

```yaml
database:
  type: sqlite   # or: mysql
  file: data.db
  host: localhost
  port: 3306
  database: universaladmin
  username: universaladmin
  password: ""
  ssl: true
  trust-server-key: false
  pool-size: 10
```

`CoreSettings.readDatabaseConfig(settingsService)` reads the individual
typed `database.*` settings (see
[docs/development/settings.md](../development/settings.md)) and builds a
`DatabaseConfig` record from them (see
[`src/main/java/dev/universaladmin/storage/DatabaseConfig.java`](../../src/main/java/dev/universaladmin/storage/DatabaseConfig.java)).
`storage.jdbc.DataSourceFactory` is the only place that builds a pooled
`javax.sql.DataSource` (HikariCP) from it - SQLite gets a pool of size 1
(SQLite has no real concurrent write concurrency), MySQL/MariaDB gets the
configured pool size. The MariaDB JDBC driver is also used for "real" MySQL
- it speaks the MySQL protocol, and a second driver just for MySQL would be
an additional dependency without benefit. `MySqlLogin` decides whether the
driver may ask MySQL 8 for the key it encrypts the password with when there is no
SSL (`allowPublicKeyRetrieval`): only on the same machine, or if the owner says
so. User documentation (SQLite vs.
MySQL, when which makes sense) is in
[docs/user/database.md](../user/database.md).

`StorageService` is this system's "database manager" - a name the code
deliberately doesn't carry, to avoid introducing a second abstraction next
to `DataSourceFactory`/`MigrationRunner` doing the same thing.

### HikariCP as the Connection Pool

HikariCP is the only connection-pool library in the project (see
[decisions/0003-repository-storage.md](decisions/0003-repository-storage.md))
- no pool implementation of our own. For SQLite the pool is deliberately
limited to size 1 (see above); for MySQL/MariaDB it uses the configured
`database.pool-size`. Who waits for a connection gives up after 10 seconds
with MySQL/MariaDB (5 on the proxies) and after HikariCP's 30 with SQLite,
where one long write keeps everybody waiting. The start does not depend on
that: it makes a single attempt to connect, for which the driver has its own
30 seconds. HikariCP also resets the state of every connection
(autocommit, read-only, catalog) before returning it to the pool -
`Transactions` (see below) deliberately relies on that instead of
restoring `setAutoCommit(true)` itself.

### SQLite Pragmas

`DataSourceFactory` sets four pragmas for SQLite via the JDBC URL
(`?journal_mode=WAL&synchronous=NORMAL&foreign_keys=on&busy_timeout=5000`):

- `journal_mode=WAL` - lets future readers proceed without waiting on the
  single writer, instead of the default rollback journal. Creates two
  additional files next to the `.db` file (`-wal`, `-shm`).
- `synchronous=NORMAL` - the documented safe combination for WAL (fsync at
  checkpoints, not on every commit).
- `foreign_keys=on` - SQLite doesn't enforce foreign keys per connection by
  default; explicitly enabled so `REFERENCES` constraints in migrations
  actually take effect.
- `busy_timeout=5000` - avoids an immediate "database is locked" if
  something outside the pool (e.g. a backup tool) briefly locks the file.

`storage.backup.DataBackup` copies the data folder with the SQLite database
before the first start of another version - see
[ADR 0034](decisions/0034-backup-before-an-update.md).

## Dialect Differences

SQLite and MySQL/MariaDB aren't syntactically compatible, in particular:

- Auto-increment: SQLite `INTEGER PRIMARY KEY AUTOINCREMENT` vs. MySQL
  `BIGINT AUTO_INCREMENT PRIMARY KEY`.
- Upsert: SQLite `INSERT ... ON CONFLICT (id) DO UPDATE SET ...` vs. MySQL
  `INSERT ... ON DUPLICATE KEY UPDATE ...`.
- `CREATE INDEX IF NOT EXISTS`: SQLite and MariaDB accept it, real MySQL
  (not MariaDB) doesn't - `CREATE INDEX` there has no `IF NOT EXISTS`
  (unlike `CREATE TABLE IF NOT EXISTS`, which works everywhere). Doesn't
  need its own check anyway: `MigrationRunner` already guarantees every
  migration runs at most once - an index-creating
  `Statement#execute(...)` simply drops the `IF NOT EXISTS`, see
  `PlayerProfileIndexMigration`/`ModerationPunishmentIndexMigration`.

Every migration/repository affected by this checks
`connection.getMetaData().getDatabaseProductName()` and picks the matching
SQL variant - see `AuditSchemaMigration` and `JdbcPlayerProfileRepository`
as examples. There is deliberately no SQL abstraction layer (no
JPA/Hibernate) on top; at the current number of tables that's more
overhead than benefit, see
[decisions/0003-repository-storage.md](decisions/0003-repository-storage.md).

## Migrations

`Migration` is a forward-only schema change:

```java
public interface Migration {
    int version();
    default String namespace() { return ""; }
    String description();
    void migrate(Connection connection) throws SQLException;
}
```

`MigrationRunner` runs every registered migration in version order and
tracks progress in a `schema_version` table. It applies every migration
whose version is not recorded there yet - not only those above the highest
applied one - so a migration added in a later release with a lower number
(e.g. a core migration after module migrations already ran) still runs. On
MySQL/MariaDB the whole run holds a named database lock
(`GET_LOCK('universaladmin_migrations')`), so servers of a network that
start at the same time against one database migrate one after another.

A version is unique within its namespace:

- **1-999**: core migrations (e.g. `AuditSchemaMigration`, version 1),
  registered directly in `UniversalAdminPlugin`.
- **1000-1020**: the built-in modules from before 2.0, in the same shared
  numbering (e.g. `PlayerProfileMigration`, version 1000). No new ones are
  added.
- **Built-in modules** (since 2.0) return their module id from
  `Migration#namespace()` - `ModuleId.core("schedule").toString()`, so
  `core:schedule` - and number their migrations from 1. Nobody has to know
  which numbers other branches use, and a failure stays with the module (see
  below). A module with older numbers does the same for what is new; the
  shared numbering runs first, so its old tables are there.
- **Extensions** (since API 1.8) return their own name from
  `Migration#namespace()` and number their migrations from 1. They are
  tracked in `ua_extension_migrations (namespace, version)`, apart from
  UniversalAdmin's numbering and every other extension's, so two extensions
  can never take each other's numbers. An extension written before 1.8
  (empty namespace) shares UniversalAdmin's numbering in `schema_version` as
  before and picks a range far away from the built-ins, such as 50 000-50 999.
  A collision (same namespace and version, different migration) is refused
  at startup. Migrations of the shared numbering run first, so an
  extension's migrations can build on UniversalAdmin's tables.

### When a migration fails

- **In the shared numbering:** the start ends. Any module may use those
  tables.
- **In the namespace of a built-in module:** that module becomes `FAILED`,
  with the reason in the log, and so does every module that depends on it.
  Everything else runs. The next start tries again. `MigrationRunner` knows
  whom to put it down to because `ModuleContext#registerMigration` registers
  every migration for its module, so a namespace needs no further
  declaration. Two modules sharing one would both fail. A module that can do
  without a table registers that migration in `onEnable` and catches the
  failure, like moderation for the notes on punishments
  ([ADR 0040](decisions/0040-punishment-numbers-and-notes.md)).
- **In the namespace of an extension:** the same for the extension's module.
  It is not tried again until the next start, or until the extension is
  loaded anew.

On SQLite, UniversalAdmin's own migrations each run in one transaction,
whichever numbering they use, so an interrupted first start leaves nothing
half done. MySQL commits every `CREATE`/`ALTER` on its own; there a migration
that was cut off has to be repaired by hand.

Used versions: 1-2 audit, 3 network tables (`ua_network_servers`,
`ua_network_players`, `ua_network_messages`), 4 `ua_network_players.vanished`, 1000-1001 players, 1002-1003
punishments, 1004 vanish state, 1005 staff-mode snapshots, 1006
maintenance state, 1007 whitelist, 1008 `ua_player_notes`, 1009
`ua_reports`, 1010 `ua_reports.server`, 1011 `ua_import_records` (see
[ADR 0015](decisions/0015-punishment-import.md)), 1012 `ua_maintenance` (see
[ADR 0017](decisions/0017-maintenance-scopes.md)), 1013 `punishments.template` (see
[ADR 0018](decisions/0018-punishment-templates.md)), 1014 `ua_whitelist` and
`ua_whitelist_state` (see [ADR 0019](decisions/0019-network-whitelist-and-vanish.md)), 1015
`ua_player_addresses` and `ua_alt_key` (see [ADR 0020](decisions/0020-alt-detection.md)), 1016
`punishments.mute_kind` (see [ADR 0022](decisions/0022-mute-kinds-and-voice-chat.md)), 1017
`ua_nicks` (see [ADR 0025](decisions/0025-nick-system.md)), 1020
`ua_staff_snapshots` (replaces `staff_mode_snapshots`, with a scope per server).
In the namespace `core:ranks`: 1 `ua_staff_ranks` (see
[ADR 0036](decisions/0036-staff-ranks.md)).

Modules with a numbering of their own: `core:backups` 1
`ua_inventory_backups`, `ua_inventory_restores` and `ua_inventory_handouts` (see
[ADR 0030](decisions/0030-inventory-backups.md)), 2 `ua_inventory_restores.asked_as`,
`core:players` 1 `player_profiles.seen_before` (both for
[ADR 0025](decisions/0025-nick-system.md)), `core:chat` 1
`ua_chat_violations` (see [ADR 0031](decisions/0031-chat-protection.md)),
`core:reports` 1 `ua_report_comments`,
`core:moderation` 1 `ua_punishment_notes` (see
[ADR 0040](decisions/0040-punishment-numbers-and-notes.md)),
`core:notices` 1 `ua_player_notices` (what waits for a player who was offline,
and whether they have seen it: see
[Warnings for somebody who is offline](../user/modules/moderation.md#warnings-for-somebody-who-is-offline)),
`core:alerts` 1 `ua_alerts_off` (see [ADR 0041](decisions/0041-staff-alerts.md)).

A migration registered after the start-up run - from a module's
`onEnable` rather than its `onLoad` - runs right away when it is
registered (since 1.9.1), so its tables exist before the module uses them.

Migrations run at plugin start (`ModuleManager#applyMigrations`, between
every module's `onLoad` and `onEnable`), and once more for each extension module when its plugin
registers it - see [threading.md](threading.md) for the exception to the
"no blocking on the main thread" principle this represents.

## Character set

On MySQL/MariaDB a table takes the character set of its database unless its
`CREATE TABLE` names one, and a `latin1` or `utf8mb3` table refuses a whole row
for one character it does not know. `storage.jdbc.Utf8mb4Tables` therefore
makes sure at every start that UniversalAdmin's tables are `utf8mb4`: right
after the migrations (`JdbcStorageService#storeEveryCharacter`), when new
tables are still empty. That is the one place for it - a migration of
UniversalAdmin does not have to name a character set, but **every new table
has to be added to `Utf8mb4Tables.OWN`** (a test fails otherwise).

If a table cannot be converted, `StorableTextDataSource` saves a refused row
once more with `?` for what the table does not know. Why it is a check and not
a migration, which collation the tables get, and what other servers notice:
[ADR 0042](decisions/0042-utf8mb4-tables.md).

- **Extensions:** UniversalAdmin does not touch their tables and does not
  replace anything in them. End your `CREATE TABLE` with
  ` CHARACTER SET utf8mb4` on MySQL/MariaDB (SQLite does not know the clause,
  so ask `connection.getMetaData().getDatabaseProductName()`), and keep an
  indexed text column at 191 characters or less if servers with a database
  from before MySQL 5.7 or MariaDB 10.2 should be able to use it.
- **Comparing texts of two tables** in one statement (`JOIN`, `UNION`) fails
  with "Illegal mix of collations" if both are `utf8mb4` with different
  collations, and they may be: use numbers for that, or two statements.
- **The connection** speaks `utf8mb4` whatever the server's default is; the
  MariaDB driver sees to that, for the plugin and for the proxies (checked
  against a server with `--skip-character-set-client-handshake`).

## Table names

New tables carry a prefix - `ua_` for UniversalAdmin itself, the
extension's own for extensions - so they never collide with another
plugin's tables in a shared MySQL database. The tables from before 1.0
(`punishments`, `player_profiles`, `whitelist_entries`, ...) keep their
names; renaming them would risk data for no benefit.

## Adding a New Migration

1. Write a `Migration` implementation in the module's package, with the
   module's id as `namespace()`, from version 1 - or after the highest version
   the module uses there.
2. Register it in `Module#onLoad`: `context.registerMigration(...)`.
3. A migration is forward-only - never modify an already-released
   migration after the fact; add a new one with a higher version instead.

## Health

`StorageService` tracks a `DatabaseHealth` (`DISCONNECTED`, `CONNECTING`,
`READY`, `FAILED`):

```java
public enum DatabaseHealth {
    DISCONNECTED, CONNECTING, READY, FAILED
}
```

The constructor sets `CONNECTING`, builds the pool via
`DataSourceFactory`, and validates a connection (`Connection#isValid`);
success sets `READY`, any error sets `FAILED` and rethrows the exception.
`close()` sets `DISCONNECTED`. `UniversalAdmin#status()` maps that onto the
coarser `ComponentStatus` (`READY→ONLINE`, `CONNECTING→DEGRADED`,
`FAILED`/`DISCONNECTED→OFFLINE`) that `/admin` displays.

**This is a start/stop snapshot, not a running live check** - a remote
database going down mid-operation (e.g. the MySQL server crashes) doesn't
retroactively change this value. A periodic health check would be
possible, but is deliberately deferred: it would need a recurring task
(`TaskScheduler` doesn't offer one today, see [threading.md](threading.md))
and the practical benefit without an auto-reconnect or auto-restart
strategy behind it is limited. What a login does in the meantime is decided
per login: [ADR 0033](decisions/0033-login-without-the-database.md).

**The log says once that the database is gone, and once that it is back.**
`storage.DatabaseOutage` hears of both from the pool (`WatchedDataSource`,
around every `getConnection()`): the first failure is a warning with the
reason, the first connection afterwards a line with how long it took, counted
from when the first caller began to wait. In
between, its log filter keeps back what the plugin and the modules log about
a lost connection (SQL state 08, or a pool that cannot connect) - warnings go
to `FINE`, something severe stays as one line without the stack trace - and
the last line counts and names it. Every other error passes unchanged. The
filter sits on the plugin's logger and, through `ModuleContext`, on the
logger of every module, extensions included. All a module has to do is to
hand the exception to its logger.

HikariCP writes past that filter: through SLF4J, straight to the Log4j of the
server. `PoolLog` is a filter in there, on the relocated package only, so that
other plugins with a HikariCP of their own are not affected. A connection that
broke belongs to the outage. A connection that was found dead, with the advice
to use a shorter `maxLifetime`, can be either: the first sign of an outage, or
a database that closes unused connections earlier than the pool. So the message
waits until a connection is given at least a second later, and is dropped if the
database turns out to be gone. Log4j's core is on every Paper server, but not in
its API: it is a compile-only dependency, and if it does not fit, the pool's
messages stay as they are.

`JdbcStorageService#silent` knows of an outage before the log does, as soon as
somebody has waited for two seconds while the pool has connections to spare. The
doctor asks it, because its checks end after five seconds and the pool gives up
after ten.

**Decision: a complete DB failure at startup disables the whole plugin, no
degraded operation.** `StorageService` is a *critical* bootstrap component
(see
[modules.md](modules.md#failure-isolation-whats-critical-what-isnt)) - if
the constructor throws, `UniversalAdminPlugin#bootstrapCore` aborts and the
plugin disables itself before any module loads. There's deliberately no
"storage-less" mode: every built-in module assumes a working database, and
a plugin that appears to start normally but can't persist anything is
worse failure behavior than a plugin that doesn't start at all.

## Transactions

For repository methods that need to run multiple statements atomically
(e.g. two tables for one logical change), there's
`dev.universaladmin.storage.Transactions`:

```java
Transactions.run(dataSource, scheduler, connection -> {
    // multiple PreparedStatements over the same connection
    return result;
});
```

Runs like any other JDBC call through the given `TaskScheduler` (never the
main thread, see [threading.md](threading.md)), sets `autoCommit=false`,
commits on success, fully rolls back on any exception and rethrows it
(unchecked exceptions unchanged, `SQLException` wrapped in
`StorageException`). A repository method with only one statement doesn't
need this - a single statement is already atomic on its own.
