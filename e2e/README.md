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
The ones Gradle downloaded are found, too. Everything takes about 20 minutes.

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
with releases the test makes up ([`lib/github.mjs`](lib/github.mjs)).
They stop with the run, also when it is interrupted.

`.server/run/<file>/` is the folder of each server and stays until the next
run - `console.log` in there is the whole console. One run at a time.

## Not covered

- Network mode: several servers, MySQL/MariaDB, the Velocity plugin.
- The extensions. `updates` installs and updates one that does nothing.
- Online mode and what needs Mojang's servers: skins, looking up players who
  never joined.
- What a client looks like. The tests read what is sent to it: names and
  descriptions of items, not how a menu is drawn.
- On versions no client speaks yet, the client's own side: it plays through
  a translation.
