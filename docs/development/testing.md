# Testing

## Principle

Business logic (services, actions, non-trivial migrations) must be
testable without a running Paper server. That's the real test of whether
the layering from [ARCHITECTURE.md](../../ARCHITECTURE.md) was actually
followed - if a service can't be tested without Bukkit mocking, business
logic probably ended up somewhere that should have stayed frontend/adapter.

## Tools

- JUnit 5 (Jupiter) - test framework.
- Mockito - available (`testImplementation`), but not the first choice:
  see below.
- Node.js with Mineflayer - only for the [end-to-end tests](#end-to-end-tests-a-real-server-real-clients).
- No Paper server mocking framework (MockBukkit or similar) set up
  currently. Becomes relevant once `GuiPage` implementations or Bukkit
  event listeners with meaningful logic of their own show up (see
  [ROADMAP.md](../../ROADMAP.md) Phase 1) - don't add it prematurely
  before then.

## Repositories: Fakes Instead of Mocks

A service depends on a `Repository` *interface* - that can be faked with a
simple in-memory implementation instead of mocking every method with
Mockito. A fake behaves like a real implementation (consistent state
across multiple calls), a mock only responds to what was explicitly
programmed - for repository tests, a fake is usually the test that
actually checks service behavior instead of just the call sequence.

Example:
[`PlayerServiceTest`](../../src/test/java/dev/universaladmin/modules/players/PlayerServiceTest.java)
- a `record` implementing `PlayerProfileRepository` against a
`ConcurrentHashMap`, directly in the test class.

Mockito is the right choice when a dependency needs to simulate *behavior*
a simple fake can't reasonably represent (e.g. a failure case hard to force
through real state).

## Migrations: a Real SQLite Database, No Mock

Test `Migration`/`MigrationRunner` against a real, temporary SQLite file
(`@TempDir` + `DataSourceFactory`), not against a mocked `Connection` - SQL
syntax errors only show up against a real database. Example:
[`MigrationRunnerTest`](../../src/test/java/dev/universaladmin/storage/MigrationRunnerTest.java).

**Important on Windows:** close the `DataSource` (HikariCP) created by
`DataSourceFactory.create(...)` at the end of the test
(`((AutoCloseable) dataSource).close()`), or JUnit's `@TempDir` can't
delete the file after the test because SQLite is still holding it open.

## Settings/Config: a Real `YamlConfiguration`, No Mock

Same as for migrations: test `YamlSettingsService` against a real
(in-memory) `org.bukkit.configuration.file.YamlConfiguration`
(`config.loadFromString("gui:\n  page-size: 27\n")`), not against a mocked
`FileConfiguration` - `YamlConfiguration` is a plain data-structure class
in `paper-api`, no server needed. For a reload between two values, an
`AtomicReference<YamlConfiguration>` read by the `Supplier<FileConfiguration>`
is enough. Example:
[`YamlSettingsServiceTest`](../../src/test/java/dev/universaladmin/settings/YamlSettingsServiceTest.java).

Test `YamlLocaleMessageService` the same way, against real `lang/*.yml`
files written into a `@TempDir`, not against a mocked message map - see
[`YamlLocaleMessageServiceTest`](../../src/test/java/dev/universaladmin/localization/YamlLocaleMessageServiceTest.java).
`SettingsService` itself (only for `general.language`) is fine to mock
here, because this test isn't checking the settings system, only the
locale fallback logic.

## Binary Compatibility: Every Supported Paper Version

The jar is compiled against one Paper API but runs on every version from
1.21.7 to the newest. Compiling against the others (the CI does) is not
enough: a method whose signature differs - e.g. between Adventure 4 on Paper
1.21 and Adventure 5 on Paper 26 - compiles and fails with
`NoSuchMethodError` only on the other version. `./gradlew binaryCompatibility`
(part of `check`, so of every `build`) resolves every class, method and field
the plugin's own classes use in the server's API against Paper 1.21.7,
1.21.11 and the version compiled against
(`gradle/binary-check/BinCheck.java`, Java 25). The CI runs it once more
with the jar built against the newest Paper version.

## The Shaded Jars

The tests run with the libraries as they were published, the plugin with the
copies in its jar: moved to another package, and without the classes that seem
unused. What breaks on the way only shows in the built jar, so two tasks look
at that one (both part of `check`, so of every `build`):

- `verifyShadedJarDrivers` (core): opens a SQLite database and logs in to an
  imitation of MySQL 8, with nothing but the jar
  (`ShadedJarDriverSmokeTestMain`).
- `verifyServiceFiles` (core and both proxy plugins): everything named in
  `META-INF/services` is in the jar, and the MariaDB driver finds its login
  methods, value types and TLS plugin
  (`gradle/service-check/ServiceCheck.java`).

## End-to-End Tests: a Real Server, Real Clients

What only shows on a running server - what other players see, what is in an
inventory after a restart, whether a menu opens - is tested in
[`e2e/`](../../e2e): it starts a real Paper server with the built plugin and
plays the features through with [Mineflayer](https://github.com/PrismarineJS/mineflayer)
clients. Needs Node.js 22.13 or newer and a JDK (21 for Minecraft 1.21.x, 25 for
26.x; the ones Gradle downloaded are found too).

```bash
./gradlew shadowJar
npm --prefix e2e ci        # once
npm --prefix e2e test
```

Only some of them, by file name or by a part of the scenario's name:

```bash
npm --prefix e2e test -- vanish staff-mode
npm --prefix e2e test -- "temporary ban"
```

Without playing anything, in a few seconds: whether every name in `e2e/` is
defined, every import exported and every text asked for in the language file.
The CI does this first.

```bash
npm --prefix e2e run check
```

| Variable | Default | Meaning |
|---|---|---|
| `E2E_MINECRAFT_VERSION` | `1.21.11` | Version of the Paper server. If no client speaks it yet, ViaVersion and ViaBackwards on the server translate for the newest one |
| `E2E_JAR` | newest `build/libs/universaladmin-core-*.jar` | Plugin to test |
| `E2E_JAVA_HOME` | found on its own | JDK that runs the server |
| `E2E_TIMEOUT_FACTOR` | `1` | `3` waits three times as long for everything - slow machines, a debugger |
| `E2E_PART` | - | `2/4` runs the second of four parts, for four machines that share the work; `database` runs the ones with a MySQL or MariaDB database, which are in none of the four |
| `E2E_DATABASE` | an installed MariaDB, started for the run | Database for the scenarios that need one: `mysql://user:password@host:port`, see [A database](../../e2e/README.md#a-database) |
| `E2E_MARIADB_HOME` | found on its own | Folder of a MariaDB to start for the run |
| `E2E_TELEMETRY` | - | Folder of a built `nicki41-telemetry`, the server for the [usage statistics](../user/telemetry.md), which is a project of its own: `statistics` starts it with an empty database and needs about 20 minutes, because nothing is sped up. Without it `statistics` is skipped, in the CI as well |
| `E2E_VERBOSE` | - | `1` prints every menu page the crawl opens |

Everything a run writes is in `e2e/.server/` (git-ignored): `cache/` with the
downloads, each checked against its published checksum, and `run/<file>/`
with the folder of each test server, kept until the next run - `console.log`
in there is the whole console. The servers listen on 127.0.0.1 only, run in
offline mode and send no usage statistics (`statistics` sends them to this
machine). One run at a time.

The [CI](../../.github/workflows/e2e.yml) runs them for every pull request on
Minecraft 1.21.11, every week also on 1.21.7, the oldest supported version,
and on 26.4.1, and by hand on any other. When a newer Minecraft is out and the
test clients can join it, it takes the place of 26.4.1 in the workflow. Four
machines share the scenarios. A fifth plays the ones with a database, most of
them with two servers, on MySQL 8.4; every week and by hand two more do the
same on MySQL 8.0 and MariaDB. If something fails, the server logs are attached.

### Adding a Scenario

A file in `e2e/scenarios/` is one server; its scenarios run on it in order.

```js
import { assert, suite, t } from '../lib/harness.mjs'

suite('kick', ({ server, scenario }) => {
  scenario('a kick disconnects with the reason', async () => {
    const mod = await server.join('KickMod', { op: true })
    const guest = await server.join('KickGuest')
    await mod.run('/kick KickGuest enough', t('moderation.result.kick', 'KickGuest', 'enough'))
    assert.match(await guest.kicked(), /enough/)
  })
})
```

Two servers in [network mode](../user/network.md) on one database, in a file
called `network-*`:

```js
import { assert, joinKnown, network, t } from '../lib/harness.mjs'

network('network-kick', ({ lobby, survival, scenario }) => {
  scenario('a kick reaches the other server', async () => {
    const mod = await lobby.join('KickMod', { op: true })
    // The servers tell each other every five seconds who is online.
    const guest = await joinKnown(survival, 'KickGuest', mod)
    await mod.run('/kick KickGuest enough', t('moderation.result.kick', 'KickGuest', 'enough'))
    assert.match(await guest.kicked(), /enough/)
  })
})
```

`lobby.line.cut()` takes the database away from one server, `lobby.line.open()`
gives it back.

- **Check the effect, not only the reply**: what another client sees, what
  `server.nbt(...)` says, what is in the file after a restart, what
  `server.ping()` shows in the server list.
- **Texts come from the language files** (`t(key, ...arguments)`, `de(...)`
  for German), never typed again; `ANY` stands for an argument that does not
  matter.
- **Wait for something**, with `until(...)`, `player.sees(...)` or
  `menu.find(...)` - never for a fixed time.
- **Two answers that must be the same** are compared with `player.replyTo(line)`: it
  gives back the first one, whatever it says.
- **Clicking** goes by the text: `menu.click(...)` in a menu,
  `player.clickText(...)` in the chat.
- **Releases on GitHub** are made up by the scenario: `new GitHub()` from
  [`lib/github.mjs`](../../e2e/lib/github.mjs) answers in its place for a server
  with `server.flags = github.flags`. Nothing else is reachable from a test server.
  Another site is a `new Sites(...)` ([`lib/sites.mjs`](../../e2e/lib/sites.mjs)).
- **An extension** that does nothing comes from `extensionJar(...)`
  ([`lib/extension.mjs`](../../e2e/lib/extension.mjs)), also as one of the
  official ones or switched off.
- **More than three minutes** for one scenario have to be asked for:
  `scenario(title, run, { times: 3 })` is up to nine.
- **What a player must not know**: `player.packets.holding('RealName')` searches
  everything the server sent to that client, also what the game does not show,
  such as hover texts, the commands behind buttons and the data of a skin
  (`nick-leaks.test.mjs`).
- **What the server saved about a player** is NBT: `nick-respawn.test.mjs` reads and
  changes it with `prismarine-nbt`, to be a server that an older version left behind.
- **Names of their own**: players leave after each scenario, but what is in
  the database stays.
- **The chat protection is on**, as on every new server: a sixth message
  within five seconds is not sent, nor is a fourth one that says the same.
  Operators are not checked; other players who write a lot get
  `{ permissions: ['chat.protection.bypass'] }`. A server that is updated
  from an older version is a `suite(name, { existing: true }, ...)`.
- An exception or error of UniversalAdmin in the server log fails the
  scenario, whatever it checked itself.
- A scenario that fails because of a bug nobody fixed yet becomes
  `scenario.knownBug(title, reason, run)`: it runs and is listed, but does
  not fail the run - and says so once it passes. With `{ fixedIn: '2.2.0' }`
  as the last argument it counts like any other from that version on.

## What's Still Missing

- The end-to-end tests do not cover a real proxy (of the proxy plugins only the
  login to the database and their checks), moving players between servers, the
  extensions, and anything that needs Mojang's servers (skins, looking up
  players who never joined).
