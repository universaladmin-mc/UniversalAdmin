# Installation

## Supported versions

| UniversalAdmin | Server | Java |
|---|---|---|
| 1.1 and newer | **Paper 1.21.7 - 1.21.11, 26.1.1 - 26.4.1** (and Purpur on those) | 21+ (26.x needs 25, like Paper itself) |

One jar for all of them. It is Java 21 bytecode with `api-version: '1.21.7'`
and only uses API that exists on every listed version (the build compiles
against the oldest and the newest). Every version is boot-tested with a
smoke test before it is listed. The exact list is
[`supported-versions.txt`](../../supported-versions.txt) - Modrinth shows the
same.

**New Paper versions** are picked up automatically: a weekly workflow tests
every new Minecraft version on Paper (no pre-releases or release candidates)
and, if UniversalAdmin runs on it, adds it to the current release on Modrinth
right away (see
[docs/release/releasing.md](../release/releasing.md#compatibility)).

Below 1.21.7 the dialog API the menus' text input uses does not exist, so
older servers refuse to load the plugin. Spigot, CraftBukkit and Folia are
not supported.

Networks (Velocity, BungeeCord): install UniversalAdmin on every server -
see [network.md](network.md).

## Install

1. Download `universaladmin-core-<version>.jar` from
   [Modrinth](https://modrinth.com/plugin/universaladmin) or the
   [GitHub releases](https://github.com/universaladmin-mc/UniversalAdmin/releases)
   (each release lists a SHA-256 checksum).
2. Put it into the server's `plugins/` folder and start (or restart) the
   server - never use `/reload`.
3. On first start UniversalAdmin creates `plugins/UniversalAdmin/` with
   `config.yml`, `lang/` (for your own texts, with every built-in text in
   `lang/reference/`) and the SQLite database.
4. Join as an operator and run `/admin`. Then
   [set up your team](team.md) - one permission per helper, moderator or admin.

Optional:

- MySQL/MariaDB instead of SQLite: [database.md](database.md).
- German texts: `general.language: de_DE` (in-game: `/admin` → Settings →
  general) - it counts at once. After a change in the
  file itself, run `/admin reload`.
- Discord logging: install the official extension, see
  [docs/extensions/discord.md](../extensions/discord.md).
- A proxy network: [network.md](network.md).

## Updating

- **Automatically:** every 6 hours UniversalAdmin checks GitHub for new
  releases - of itself and of the official extensions - and downloads a new
  one into the server's update folder; the server applies it at the next restart.
  The folder is `plugins/update/`, unless `settings.update-folder` in `bukkit.yml`
  names another one (since Paper 26.4 `misc.update-folder` in
  `config/paper-global.yml`).
  A new major version is only installed like this if it has no breaking
  changes; otherwise it waits for you, like everything else that needs a
  decision (see below). Switch it off with
  `update.auto-download: false`. Staff with
  `universaladmin.update.notify` are told - right away and when they join -
  and so is the console. The audit log says what was downloaded.
- `/admin update`, or `/admin` → Server → Updates, shows the installed and the
  newest version of every plugin, with a link to what is new and a mark at a new
  major version. Nothing is installed yet. **[Install all]** or **[Only this
  one]** downloads them; in the console that is `/admin update confirm` or
  `/admin update confirm <plugin>`. The server uses them after the next restart.
  - Exactly what you saw is installed. If there is another release by then, or
    another file under the same version, or you looked more than 10 minutes ago,
    you get the new list first.
  - Some versions of an extension need a newer UniversalAdmin. The list says so
    and installs the two together, or tells you that it is not possible yet.
  - The other way round, it warns you if an official extension would not run
    any more with the new UniversalAdmin, and whether there is a version that
    does. It only knows what the release says: no warning is not a promise.
  - An official extension that switched itself off when the server started is
    marked "switched off" and can be updated here as well. The server log says
    what it is missing. If the server did not even load an extension because
    the plugin it is made for is not installed, it is not in the list.
  - "Probably withdrawn" stands at a version that is downloaded already, if
    GitHub calls an older one the newest by now. The next restart still installs
    it, unless you delete the file the list names or install the older one, which
    the list offers if it is newer than yours and no downloaded extension needs
    the other.
  - Put no jar of UniversalAdmin or an extension into the update folder yourself.
    With two of the same plugin the server installs one now and the other at the
    restart after, so an update is refused until you have moved yours away. The
    same goes for a file there with the name of the installed jar that is not a
    download since the last start: it is never overwritten. Restart first, or
    delete it.
  - With an empty `update-folder` the server installs no updates at all,
    and `/admin update` says so instead of downloading anything.
  - "Could not be checked" comes with the reason. GitHub only answers 60
    questions per hour from one address; with several servers on one machine
    that can be used up, try again later.
- From 1.10.0 or older you need `/admin update` once to get to 2.x - those
  versions wait at every new major version, and install without asking.
- Or replace the jar by hand and restart.
- The Velocity and BungeeCord plugins only tell their console about a new
  version - replace their jar yourself and restart the proxy.

Configuration, translations and the database are migrated automatically -
nothing you configured is overwritten. Read the "Upgrading" notes in the
[changelog](../../CHANGELOG.md) before a major version.

## Building it yourself

```bash
./gradlew build
```

The plugin is `build/libs/universaladmin-core-<version>.jar` (database
drivers included). The official extensions build the same way in their own
repositories (see their READMEs).
See [docs/development/setup.md](../development/setup.md).

## Uninstalling

Remove the jar from `plugins/` and restart. Your data
(`plugins/UniversalAdmin/data.db` for SQLite, or the MySQL/MariaDB database)
is kept and not deleted automatically.
