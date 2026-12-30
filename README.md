<img src="assets/icon.png" alt="UniversalAdmin" width="96" align="right">

# UniversalAdmin

[![Build](https://github.com/universaladmin-mc/UniversalAdmin/actions/workflows/build.yml/badge.svg)](https://github.com/universaladmin-mc/UniversalAdmin/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Modrinth](https://img.shields.io/badge/Modrinth-universaladmin-00AF5C)](https://modrinth.com/plugin/universaladmin)
[![Servers](https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Ftelemetry.0nicki.de%2Fv1%2Fstats%3Fplugin%3Duniversaladmin&query=%24.total.servers&label=servers&color=brightgreen&cacheSeconds=600)](https://telemetry.0nicki.de/?plugin=universaladmin)
[![Players](https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Ftelemetry.0nicki.de%2Fv1%2Fstats%3Fplugin%3Duniversaladmin&query=%24.total.players&label=players&color=blue&cacheSeconds=600)](https://telemetry.0nicki.de/?plugin=universaladmin)

UniversalAdmin is a free all-in-one admin plugin for Paper servers. Your team
looks after players, punishments, reports, the chat, worlds and the server
itself in one menu, `/admin`, or with commands, and every admin action is in
one audit log. It runs on a single server or a whole Velocity or BungeeCord
network and needs no other plugin.

Free extensions connect it with [TAB](https://github.com/universaladmin-mc/universaladmin-tab),
[Simple Voice Chat](https://github.com/universaladmin-mc/universaladmin-voicechat),
[Discord](https://github.com/universaladmin-mc/universaladmin-discord),
[PlaceholderAPI](https://github.com/universaladmin-mc/universaladmin-placeholders),
[Vault](https://github.com/universaladmin-mc/universaladmin-vault),
[CoreProtect](https://github.com/universaladmin-mc/universaladmin-coreprotect),
[WorldGuard](https://github.com/universaladmin-mc/universaladmin-worldguard) and
[MiniMOTD](https://github.com/universaladmin-mc/universaladmin-minimotd).

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/) ·
[Download](https://modrinth.com/plugin/universaladmin) ·
[Changelog](CHANGELOG.md) ·
[Roadmap](ROADMAP.md) ·
[Report a bug](https://github.com/universaladmin-mc/UniversalAdmin/issues)

## What it does

| Part | What you can do with it |
|---|---|
| [**Punishments**](docs/user/modules/moderation.md) | Kick, ban, IP ban, mute, warn and freeze, bans and mutes also for a time. Templates go one step further each time: `/punish Steve spam` warns first and mutes the next time. Every punishment has a number, a place in the history and room for notes. Warnings wait for players who are offline. |
| [**Reports**](docs/user/modules/reports.md) | Players type `/report`, staff get a message they can click. They claim, resolve or reject the report and teleport to where it was made. |
| [**Staff ranks**](docs/user/team.md) | Helper, moderator, admin and owner: one permission each, with the usual rights. Nobody can act against somebody of the same or a higher rank, not even while they are offline. |
| [**Staff tools**](docs/user/modules/staff-tools.md) | Vanish, godmode, and a staff mode with tools in the hotbar for inspecting, freezing and teleporting. Your own inventory comes back afterwards, also after a crash. |
| [**Alerts**](docs/user/alerts.md) | Everybody on the team chooses what they are told: reports, punishments, lag, updates and more. |
| [**Chat**](docs/user/modules/chat.md) | Staff chat, chat lock, slow mode, clearing the chat. The chat protection stops advertising, blocked words, spam and shouting, also on signs, in books and in item names. |
| [**Nick**](docs/user/modules/nick.md) | Staff play under another name and skin. Punishments and the audit log keep the real name, and staff with the permission see it. |
| [**Players**](docs/user/modules/players.md) | Everybody who is or was on the server, with search. On a profile: heal, feed, fly, gamemode, speed, effects, teleports, and the inventory and ender chest, which you can edit while the player uses them. |
| [**Inventory backups**](docs/user/modules/backups.md) | What players carry is saved when they die, leave, join or change worlds. Give back everything, the ender chest or a single item, also to somebody who is offline. |
| [**Server**](docs/user/modules/server.md) | Announcements in the chat, as a title or in the action bar, maintenance with a list of who may join, restart and shutdown with a countdown. |
| [**Schedule**](docs/user/modules/schedule.md) | Restarts, messages, clean-ups and more at fixed times, planned in the menu without cron syntax. Staff can skip or postpone tonight's restart with a click. |
| [**Worlds**](docs/user/modules/worlds.md) | Time, weather, difficulty, spawn, world border and all gamerules, for each world. |
| [**Whitelist**](docs/user/modules/whitelist.md) | With reasons, notes and access that ends by itself, for one server or the whole network. |
| [**Performance**](docs/user/modules/performance.md) | TPS, tick time, memory and entities, alerts when the server is slow, and an entity clear that spares players, villagers, pets and everything named. |
| [**Doctor**](docs/user/doctor.md) | `/admin doctor` says what is wrong with your server and what to do about it, from the database to a typing mistake in the config. |
| [**Audit log**](docs/user/audit-log.md) | Who banned whom, who changed which gamerule, who edited whose inventory. Filter by staff member, module and time. |
| [**Import**](docs/user/import.md) | Bans, mutes, warnings and kicks from LiteBans, AdvancedBan, the vanilla ban lists and EssentialsX, with a preview first. |

The modules you do not need can be switched off under `modules` in the
`config.yml`. Menus and messages are in English and German, in the language of each player's
game, and every text can be changed.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1, one jar for all of them |
| Java | the one your Paper version needs (21 or newer) |
| Database | none to set up (SQLite); MySQL or MariaDB for a network |
| Proxy, for a network | Velocity 3.4 or newer, BungeeCord or Waterfall for 1.21 or newer |

Every listed version is started and tried before it is added; new Minecraft
versions are tested every week. The tests with real game clients run on 1.21.7,
1.21.11 and 26.4.1. Two servers that share a database are tested with MySQL 8.4
and MariaDB 11.8 on 1.21.11; a real Velocity or BungeeCord proxy is not part of
these tests. Purpur is built on Paper and can run it, too, but is not tested.
Spigot, CraftBukkit, Folia and versions below 1.21.7 are not supported.

## Installation

1. Put the jar from [Modrinth](https://modrinth.com/plugin/universaladmin) or
   the [releases](https://github.com/universaladmin-mc/UniversalAdmin/releases)
   into `plugins/` and restart the server.
2. Join as an operator and type `/admin`.
3. Set up [your team](docs/user/team.md). One permission makes somebody a
   helper, moderator or admin; give yourself `uarank.owner` first.
4. Look through the settings, in `/admin` → **Settings** or in
   `plugins/UniversalAdmin/config.yml`.

New versions are downloaded on their own and used from the next restart on.
Before that, the settings and the SQLite database are copied.
`update.auto-download: false` switches the download off; `/admin update` does it
by hand. More: [Installation](docs/user/installation.md).

## Networks

Install UniversalAdmin on every server behind the proxy, give them one MySQL or
MariaDB database and set `network.enabled: true`. Then

- the menu shows every server and every player of the network;
- `/admin find Steve` says where somebody is, `/admin tp Steve` takes you there;
- bans, mutes, warnings, kicks and freezes count on every server at once;
- staff chat, reports and alerts reach your team on every server;
- maintenance and whitelist work for one server or for all of them;
- there is one audit log.

The plugins for Velocity and BungeeCord are optional. They turn banned players
away at the proxy, before they reach a server. Guide:
[Network mode](docs/user/network.md).

## Commands

The ones used most. `/admin help` lists what you may use, the
[command reference](docs/user/commands.md) has all of them.

| Command | What it does |
|---|---|
| `/admin` | Opens the menu |
| `/kick`, `/ban`, `/tempban`, `/mute`, `/warn`, `/freeze` | Punish: `/ban Steve 7d griefing` |
| `/unban`, `/unmute`, `/unfreeze`, `/unwarn <id>` | Take it back |
| `/punish <player> <template>` | The next step of a punishment template |
| `/history <player>`, `/checkban <player>` | What there was, and what is in force |
| `/admin punishment <number>` | Everything about one punishment |
| `/report <player> <reason>`, `/admin reports` | Report somebody, look after reports |
| `/vanish`, `/staff`, `/sc <message>` | Vanish, staff mode, staff chat |
| `/invsee <player>`, `/endersee <player>` | Open their inventory or ender chest |
| `/tpto <player>`, `/tphere <player>` | Go to them, or bring them to you |
| `/heal`, `/feed`, `/fly`, `/gm <mode>` | For yourself, or with a name behind it for somebody else |
| `/admin restore <player> death` | Gives back what a player lost when they died |
| `/admin maintenance on\|off` | Lets only your team and chosen players join |
| `/broadcast <message>` | A message to everybody |
| `/admin schedule` | What the server does on its own, and when |
| `/admin doctor` | What is wrong with the server |
| `/lag`, `/admin entities` | How the server is doing, and what is alive on it |
| `/admin audit [player]` | Who did what, newest first |

## Permissions

A rank is one permission and brings its usual rights along. With LuckPerms:

```
/lp user Mia permission set uarank.moderator
```

| Permission | Default | Allows |
|---|---|---|
| `uarank.helper` | nobody | Answering reports, warning, muting, kicking, freezing, vanish, staff chat |
| `uarank.moderator` | nobody | Also bans, staff mode, looking into inventories, the audit log |
| `uarank.admin` | nobody | Also changing players and inventories, maintenance, restart, worlds, schedule |
| `uarank.owner` | nobody | Everything else, such as settings and updates |
| `universaladmin.reports.create` | everyone | `/report` |

Every action also has a permission of its own, for example
`universaladmin.moderation.kick`. Without a permission plugin operators have
them. All of them: [Permissions](docs/user/permissions.md).

## Good to know

- **Another plugin has `/ban`, too**, such as EssentialsX or CMI? Add the
  commands it should keep to `commands.shortcuts.disabled`. `/admin ban` always
  works.
- **After an update** nothing changes what your players or your team may do. The
  chat protection and the protection of operators are on for a new server and
  off on one that is updated, until you switch them on.
- **Alt detection** is off until you want it. It stores keyed hashes of the
  addresses, never the addresses themselves.
- **Your own texts:** copy the ones you want to change from
  `plugins/UniversalAdmin/lang/reference/` into `lang/<language>.yml` and run
  `/admin reload`. The others stay up to date with the plugin.
- **Mistakes:** dangerous actions ask first, and a wrong value in the
  `config.yml` is named in the console while the default is used.
- **What vanish cannot hide:** the sounds a vanished player makes, and the
  player count of a proxy. See
  [its limits](docs/user/modules/staff-tools.md#vanish-limitations).

## Extensions

| | Extension | What it adds |
|---|---|---|
| <img src="assets/icon-tab.png" alt="" width="32"> | [UniversalAdmin TAB](https://github.com/universaladmin-mc/universaladmin-tab) | TAB's tab list and name tags follow nicks, vanish and staff mode |
| <img src="assets/icon-voicechat.png" alt="" width="32"> | [UniversalAdmin Voice Chat](https://github.com/universaladmin-mc/universaladmin-voicechat) | Mutes in Simple Voice Chat, silent vanish, a voice group for staff |
| <img src="assets/icon-discord.png" alt="" width="32"> | [UniversalAdmin Discord](https://github.com/universaladmin-mc/universaladmin-discord) | Admin actions in Discord; as a bot also staff chat both ways, commands and report buttons |
| <img src="assets/icon-placeholders.png" alt="" width="32"> | [UniversalAdmin Placeholders](https://github.com/universaladmin-mc/universaladmin-placeholders) | Placeholders for PlaceholderAPI, such as the online count without vanished players |
| <img src="assets/icon-vault.png" alt="" width="32"> | [UniversalAdmin Vault](https://github.com/universaladmin-mc/universaladmin-vault) | A player's money and group on the profile; staff give, take and set money |
| <img src="assets/icon-coreprotect.png" alt="" width="32"> | [UniversalAdmin CoreProtect](https://github.com/universaladmin-mc/universaladmin-coreprotect) | Who broke, placed or took what, from a profile or a report, and rollbacks with a preview |
| <img src="assets/icon-worldguard.png" alt="" width="32"> | [UniversalAdmin WorldGuard](https://github.com/universaladmin-mc/universaladmin-worldguard) | Regions in the menu, and why a player cannot build somewhere |
| <img src="assets/icon-minimotd.png" alt="" width="32"> | [UniversalAdmin MiniMOTD](https://github.com/universaladmin-mc/universaladmin-minimotd) | A maintenance text of your own in the server list, with the expected end |

An extension is an ordinary Paper plugin. Yours can add commands, menu pages,
buttons on profiles, settings and database tables through a public API:
[Writing an extension](docs/extensions/getting-started.md), with an
[example](examples/example-extension) to copy. Every
[release](https://github.com/universaladmin-mc/UniversalAdmin/releases) has the
API as a jar.

## Usage statistics

UniversalAdmin reports anonymous usage statistics every 30 to 45 minutes: a
random installation id, the versions of the plugin, Minecraft and Java, and the
number of online and maximum players. It reports the same for each of its
extensions listed above, one by one and with another random id. No names, no
chat, no addresses, no list of plugins. `telemetry.enabled: false` in the
`config.yml` switches all of it off. [Exactly what is sent](docs/user/telemetry.md).

## Support

Bugs and ideas: [issues](https://github.com/universaladmin-mc/UniversalAdmin/issues).
`/admin doctor report` writes a file you can attach, without passwords,
addresses or player names. Please report security problems
[privately](SECURITY.md).

## Building

```bash
./gradlew build   # build/libs/universaladmin-core-<version>.jar
```

This also runs the tests. How the plugin is built inside:
[ARCHITECTURE.md](ARCHITECTURE.md). Pull requests are welcome, see
[CONTRIBUTING.md](CONTRIBUTING.md).

## License

[GNU GPL v3.0 or later](LICENSE). The extension API ([`api/`](api/LICENSE)) and
the example extension are under the Apache License 2.0, so extensions can have
any license. Versions up to 1.4.0 were released under Apache-2.0. Details:
[Licensing](docs/release/licensing.md).
