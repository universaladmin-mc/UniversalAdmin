# Database

UniversalAdmin needs a database to persist anything (player profiles, audit
log entries, and whatever future modules add). It works out of the box with
no setup, and optionally supports MySQL/MariaDB for servers that already run
one. This page is the user-facing companion to
[docs/architecture/storage.md](../architecture/storage.md), which covers the
internal design.

## SQLite (default)

```yaml
database:
  type: sqlite
  file: data.db
```

No installation, no server process, no credentials. The file is created
inside the plugin's own data folder: `plugins/UniversalAdmin/data.db`.

Two extra files appear next to it once the plugin has started -
`data.db-wal` and `data.db-shm`. These are SQLite's write-ahead log, not
temporary junk: don't delete them while the server is running, and if you
copy the database while the server is stopped, copy all three files
together.

**When SQLite is the right choice:** almost always, for a single Paper
server. It's the default for a reason. Reach for MySQL/MariaDB only for the
cases below.

## MySQL / MariaDB (optional)

```yaml
database:
  type: mysql
  host: localhost
  port: 3306
  database: universaladmin
  username: universaladmin
  password: ""
  ssl: true
  trust-server-key: false
  pool-size: 10
```

`type: mysql` also works against a MariaDB server - the bundled driver
speaks MariaDB's wire protocol, which MySQL servers accept too, so there's
no separate `mariadb` value to set. MySQL 8 needs UniversalAdmin 2.5 or newer:
older versions cannot log in to it with its usual settings.

**When to use this instead of SQLite:**

- Several Paper servers (e.g. a proxy network) need to share the same
  UniversalAdmin data (player profiles, punishments, audit log) instead of
  each server having its own isolated SQLite file. With
  [network mode](network.md) they also see each other live. Without it, every
  one of them runs every [scheduled task](modules/schedule.md#one-database-but-no-network-mode),
  restarts included.
- You already operate a MySQL/MariaDB server for other plugins and prefer
  one centrally-managed database over a growing set of per-plugin SQLite
  files.

Create the database and a user with access to it yourself (UniversalAdmin
does not create the database itself, only its own tables inside it):

```sql
CREATE DATABASE universaladmin CHARACTER SET utf8mb4;
CREATE USER 'universaladmin'@'%' IDENTIFIED BY 'a-real-password';
GRANT ALL PRIVILEGES ON universaladmin.* TO 'universaladmin'@'%';
```

Set a real `password` in `config.yml` before switching `type` to `mysql` -
the shipped default is an empty string, which won't authenticate against
most MySQL setups (and shouldn't be used even if it did).

### Large entries

MySQL refuses a single statement larger than its `max_allowed_packet`: 4 MB
before MySQL 8, 64 MB since, 16 MB with MariaDB. Only an
[inventory backup](modules/backups.md) with many full shulker boxes or written
books comes near it. The log says so when one was too large to be stored; then
raise it in the configuration of the database server:

```ini
[mysqld]
max_allowed_packet = 64M
```

### SSL

`ssl: true` encrypts the connection **and** makes sure that it is really your
database that answers. What that takes depends on the database server:

- **MariaDB 11.4 or newer:** nothing, as long as the user has a password. The
  server makes a certificate for itself, and proves with the password that it
  is the right one.
- **MySQL, and MariaDB before 11.4:** a certificate that was issued for the
  configured `host`, by an authority Java knows or one you added to Java's
  trust store. The certificate that MySQL 8 makes for itself is not enough.

Without that the plugin does not start and says so in the log. For a database on
the same machine or in a private network, set `ssl: false`. For one that is
reached over the internet, give the database server a real certificate
instead - without `ssl: true` everything can be read on the way.

### MySQL 8 without SSL

A user made with the example above logs in with `caching_sha2_password`, the
default since MySQL 8. Without SSL MySQL then wants the password encrypted with
a key that it sends itself. Nobody checks whether that key is really from your
database: whoever sits between the two machines can send one of their own and
read the password with it. So with `ssl: false` it depends on `host`:

- **The same machine** (`localhost`, `127.0.0.1`, `::1`): nobody can sit in
  between. It works, there is nothing to do.
- **Another machine**, which is also every other name or address, such as that
  of a database in another container (`172.18.0.1`, `mysql`): the plugin does
  not start, and the log says that the database server "only takes the password
  over a protected connection". Two ways out:
    - Give the database server a certificate and set `ssl: true` (see
      [SSL](#ssl)).
    - If nobody else is on the network in between - containers on one machine, a
      private network of your own - set `trust-server-key: true`. Never over
      the internet.

MySQL remembers who has logged in until it is restarted, and asks for less then.
So this can also show up only after the database server was restarted. MariaDB
does not use this login method by default.

### Every character

UniversalAdmin's tables store every character - emojis, Cyrillic, Polish,
Chinese - whatever character set the database has. Tables from before 2.5 took
the one of the database, which is `latin1` on many servers. Such a table
refused a ban with an emoji or a Russian word in its reason, and the ban was
not saved.

The first start of 2.5 converts them to `utf8mb4`. Nothing changes in the
entries, and tables of other plugins are not touched. The log says so:

```
Converting 23 database tables to utf8mb4, so that every character can be stored (9 MB).
Converted 23 database tables in 689 ms.
```

On a network, the first server that starts with 2.5 does it for all of them;
the others can keep running, also with an older version. While the audit log
is converted - usually well under a second, some seconds with 100 000
entries - players can join and bans count at once; only the answer to a
command can be late.

If a table cannot be converted, the log has one line that says which and why.
Everything works as before then, except that a character the table does not
know is saved as `?`. The next start tries again. What to do:

- **`ALTER command denied`**: the database user may not change tables. Give it
  that right (see the `GRANT` above) and restart.
- **`nobody could write to it meanwhile`**: the audit log is larger than
  128 MB (some 200 000 entries), and your database can only convert a table
  while nobody writes to it (MariaDB can do it in use since 11.2). A million
  entries take about half a minute on a fast disk. Convert it at a quiet
  time, best with all servers stopped:

  ```sql
  ALTER TABLE audit_log CONVERT TO CHARACTER SET utf8mb4;
  ```

- **`Lock wait timeout exceeded`**: something else was using the table, for
  example a running backup. The next start does it.

Extensions create their own tables and take care of them themselves.

## Changing the type

Every `database.*` key about the connection requires a restart to take effect - see
[Configuration](configuration.md#database). Switching `type` does **not**
migrate existing data between SQLite and MySQL; UniversalAdmin starts the
new database empty (its own migrations create the tables, but not the rows)
and you'd move data over by hand if you need to keep it.

## Startup failure

If the configured database can't be reached at all - a bad SQLite path
that can't be created, an unreachable MySQL host, a wrong password - the
whole plugin fails to start and disables itself; it does not start in a
reduced, storage-less mode. Check the server log for the error, fix the
`database.*` settings, and restart. See
[docs/architecture/storage.md#health](../architecture/storage.md#health)
for why UniversalAdmin is deliberately strict about this instead of
limping along.

## When the database stops answering

A database can fail while the server runs: the MySQL server restarts, a
backup tool locks the SQLite file, the disk is full. Bans, freezes and
temporary whitelist entries are in there, so during that time UniversalAdmin
cannot tell whether someone who logs in may join. It waits up to 5 seconds
for an answer, then this setting decides:

```yaml
database:
  when-login-check-fails: refuse   # or: allow
```

- **`refuse`** (default): the player reads that the server cannot check
  logins right now and that they should try again in a moment. Usually the
  next try works.
- **`allow`**: they join unchecked - banned players too, and they stay until
  someone kicks them.

`refuse` is the default because the usual hiccup lasts seconds: turning
someone away costs them a second click, letting a griefer back in can cost
your spawn. And while the database is down, staff cannot ban or mute anyone
either. If it is down for longer, nobody new gets in, you included. Players
who are online stay online. Fix the database, or open the server from the
console: `/admin settings set database.when-login-check-fails allow`. It applies
right away. `allow` is fine for a private server without a ban list.

The server log has one line per login, with what the database answered:

```
Refused the login of Steve: the database could not be asked about bans (no
answer within 5 seconds). See database.when-login-check-fails in config.yml.
```

A command that needs the database says after about 10 seconds that it did
not work (SQLite: 30 seconds, because there everybody shares one connection).

About the database itself the log has one warning for each outage, with the
reason, and one line when it is over. That line names what failed in
between:

```
The database cannot be reached: Socket fail to connect to 10.0.0.5:3306 - Connection refused. Until it can, ...
The database answers again, after 93 seconds. What failed meanwhile (12): Could not reload the nicks; ...
```

If the log says `Failed to validate connection` without such an outage, the
database server or a firewall in between closes connections that nobody has used
for less than two minutes. Nothing is lost, a new connection is made each time.
To get rid of the message, set `wait_timeout` on the database server to more
than 120 seconds, or the same in the firewall. There is no option for the
`maxLifetime` the message mentions.

Errors with another reason - a full disk, a locked SQLite file - are logged
one by one, with all details.

On a network, the proxy plugins have a setting of their own - see
[Network](network.md).

## Backups

**Before an update** UniversalAdmin copies its own data: when a new version
starts for the first time, the settings, language files, punishment templates
and the SQLite database go to
`plugins/UniversalAdmin/backups/<date>_before-<version>/` before anything is
changed. The newest five of these copies are kept (`update.backups` in
`config.yml`; 0 makes none).

This does not replace a backup of your server: the copies are on the same
disk. Extensions keep their own settings in their own folders.

- **SQLite:** for your own backups copy `data.db` from one of these folders,
  or stop the server and copy `data.db` together with
  `data.db-wal`/`data.db-shm` if present. Copying `data.db` alone while the
  server runs can miss the newest entries.
- **MySQL/MariaDB:** the database is **not** in the copies. Use your existing
  database backup process (`mysqldump`, a managed database's snapshot
  feature, etc.) - the same one you'd use for any other plugin's tables in
  that database.

A copy contains what the originals contain, including the database password in
`config.yml` and entries you deleted later. Do not share the folder.

### Going back to an earlier version

1. Stop the server.
2. Set aside `data.db`, `data.db-wal`, `data.db-shm` and `config.yml` in
   `plugins/UniversalAdmin/`, and put the files from the copy in their place.
   What happened since the update (new punishments, audit entries) is not in
   it.
3. Replace the plugin's jar with the earlier version from
   [the releases](https://github.com/universaladmin-mc/UniversalAdmin/releases)
   and delete `plugins/update/`.
4. Set `update.auto-download: false`, or the next restart updates again.
5. Start the server - and please
   [report](https://github.com/universaladmin-mc/UniversalAdmin/issues) what
   was wrong with the new version.

## Security

- Credentials in `config.yml` are protected the same way as any other
  Paper plugin's config: filesystem permissions on the server. There is no
  encrypted secret store today - see [SECURITY.md](../../SECURITY.md).
- The database password is never written to the server log, including at
  debug level, even when the connection fails.
- Every query UniversalAdmin runs uses parameterized `PreparedStatement`s -
  no user input is ever concatenated into SQL text.
