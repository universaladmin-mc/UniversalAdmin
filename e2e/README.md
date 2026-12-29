# End-to-end tests

Starts a real Paper server with the built plugin and plays its features
through with [Mineflayer](https://github.com/PrismarineJS/mineflayer)
clients: what other players see, what is in an inventory after a crash, what
a menu does when it is clicked.

```bash
./gradlew shadowJar        # the plugin to test
npm --prefix e2e ci        # once
npm --prefix e2e test
```

Needs Node.js 22.13 or newer and a JDK: 21 for Minecraft 1.21.x, 25 for 26.x.
The ones Gradle downloaded are found, too. Everything takes about 20 minutes,
those with a [database](#a-database) another 15.

## Only some of it

By file (`scenarios/vanish.test.mjs`) or by a part of a scenario's name:

```bash
npm --prefix e2e test -- vanish
npm --prefix e2e test -- "temporary ban"
```

Another Minecraft version or another jar:

```bash
E2E_MINECRAFT_VERSION=26.4.1 npm --prefix e2e test -- vanish
E2E_JAR=path/to/universaladmin-core.jar npm --prefix e2e test
```

(PowerShell: `$env:E2E_MINECRAFT_VERSION = '26.4.1'` first.) All variables,
how a scenario is written and what makes a good one:
[docs/development/testing.md](../docs/development/testing.md#end-to-end-tests-a-real-server-real-clients).

## A database

The files `network-*` start two servers in [network mode](../docs/user/network.md)
that share one MySQL or MariaDB database and need up to 3 GB of memory;
`mysql-*` is one server with such a database. Where it comes from:

- **MariaDB is installed** (in its usual folder on Windows, on the `PATH`, or
  in `E2E_MARIADB_HOME`): nothing to do. The run starts one of its own from
  it, with an empty data folder below `.server/run/`, on a free port of
  127.0.0.1, and stops it at the end. An installed or running database is
  not touched.
- **Another database**, for example MySQL:
  `E2E_DATABASE=mysql://user:password@127.0.0.1:3306`. The user must be allowed
  to create databases, and `mysql` or `mariadb` must be on the `PATH`. The run
  **deletes** and creates databases and users there whose names begin with
  `e2e_`. If its certificate is valid for 127.0.0.1, name a trust store with it
  in `E2E_DATABASE_TRUST_STORE` (password `changeit`), otherwise the scenario
  with SSL is skipped. On MySQL 8.4 a user with the old login method is only
  tested if the server runs with `--mysql-native-password=ON`, and updating a
  network one server at a time only from 2.5.0 on: older versions cannot log in
  to MySQL 8.
- **Neither**: they are skipped, and the run says so.

```bash
npm --prefix e2e test -- network-punishments
E2E_PART=database npm --prefix e2e test
```

There is no proxy: whatever needs one, such as moving a player to another
server, is not tested. Of the plugins for Velocity and BungeeCord
`mysql-proxies` plays the login to the database and the checks, out of their
built jars (`./gradlew shadowJar`), but not what the proxy makes of the answer.

## Where the jars come from

Each is checked against its published checksum and kept in `.server/cache/`:

| What | From |
|---|---|
| Paper, newest build of the version | [fill.papermc.io](https://fill.papermc.io) |
| ViaVersion and ViaBackwards, only for versions no client speaks yet | [Modrinth](https://modrinth.com/plugin/viaversion) |
| Older versions of UniversalAdmin, for the updates: fixed ones, and the release before the tested version, found by the tags | [its GitHub releases](https://github.com/universaladmin-mc/UniversalAdmin/releases) |

Running the tests accepts the [Minecraft EULA](https://aka.ms/MinecraftEULA)
for these servers. They listen on 127.0.0.1 only and run in offline mode;
their web requests (Mojang included) go nowhere, usage statistics and update
checks are off. Only `updates` has a GitHub: one of its own on this machine,
with releases the test makes up ([`lib/github.mjs`](lib/github.mjs)). And
`statistics` sends the usage statistics to their real server, also on this
machine and with an empty database; it only runs with
[`E2E_TELEMETRY`](../docs/development/testing.md#end-to-end-tests-a-real-server-real-clients).
They stop with the run, also when it is interrupted.

`.server/run/<file>/` is the folder of each server and stays until the next
run - `console.log` in there is the whole console. One run at a time.

## Not covered

- The proxy plugins (Velocity, BungeeCord) and what needs a proxy: moving
  players between servers.
- The extensions. `updates` and `statistics` install some that do nothing.
- Online mode and what needs Mojang's servers: skins, looking up players who
  never joined.
- What a client looks like. The tests read what is sent to it: names and
  descriptions of items, not how a menu is drawn.
- On versions no client speaks yet, the client's own side: it plays through
  a translation.
