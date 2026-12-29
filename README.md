<img src="assets/icon.png" alt="UniversalAdmin" width="96" align="right">

# UniversalAdmin

[![Build](https://github.com/universaladmin-mc/UniversalAdmin/actions/workflows/build.yml/badge.svg)](https://github.com/universaladmin-mc/UniversalAdmin/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Modrinth](https://img.shields.io/badge/Modrinth-universaladmin-00AF5C)](https://modrinth.com/plugin/universaladmin)
[![Servers](https://telemetry.0nicki.de/v1/badge/servers.svg?plugin=universaladmin)](docs/user/telemetry.md)
[![Players](https://telemetry.0nicki.de/v1/badge/players.svg?plugin=universaladmin&color=blue)](docs/user/telemetry.md)

**Documentation:** [universaladmin-mc.github.io/UniversalAdmin](https://universaladmin-mc.github.io/UniversalAdmin/)

**The free, all-in-one admin plugin for Paper.** Moderation, reports, staff
chat, vanish, staff mode, player tools, inventories, worlds, whitelist,
maintenance, performance and a full audit log - in clean in-game menus *and*
commands, on a single server or a whole Velocity/BungeeCord network, with no
dependencies and no paywall. Open source, extensible, made
to be the one admin plugin your server needs.

```
/admin          → the admin menu
/ban Steve 7d griefing    /mute Bob 1h spam    /report Griefer123 broke my house
```

## Why UniversalAdmin

- **Everything in one place.** One menu, one permission system, one audit
  log - instead of five plugins that don't know about each other.
- **Menus and commands.** Every feature works from the GUI and from chat or
  the console - same permissions, same messages, same audit trail.
- **Every action is audited.** Who banned whom, who changed which gamerule,
  who opened whose inventory - searchable in-game, with player names.
- **Fine-grained permissions.** Give helpers "kick and mute" without "ban".
  Or give a whole role with one permission.
- **Ranks that hold.** Helper, moderator, admin, owner - nobody can act against
  somebody above them, not even while they are offline.
- **Safe by design.** Dangerous actions ask for confirmation, double clicks
  are ignored, player input can't inject formatting or click events, and an
  invalid config value never crashes your server.
- **Made for networks too.** Behind Velocity or BungeeCord, every server
  sees every other one: who is where, teleports across servers, bans and
  mutes that apply everywhere at once, network-wide staff chat and alerts.
- **No dependencies.** No Vault, ProtocolLib, PlaceholderAPI or Essentials
  required. SQLite works out of the box, MySQL/MariaDB optional.
- **English and German** out of the box - every text is editable.
- **Free forever.** Open source under the GPL, no premium version, no locked
  features.

## Features

| | |
|---|---|
| **Moderation** | Kick, ban, temp-ban, IP-ban, mute, temp-mute, warn, freeze - with reason and duration presets, a punish form, full history and `/checkban`. **Chat, voice or full mutes** with Simple Voice Chat. **Punishment templates** that escalate on their own (`/punish Steve spam`), opt-in **alt detection**. Team notifications for every punishment. |
| **Reports** | `/report` for players, clickable instant alerts for staff, a reports GUI with claim/resolve/reject and one-click teleports. Spam-protected. |
| **Staff tools** | Vanish (with fake join/leave), godmode, no-collision, and a crash-safe **staff mode** with a toolbar: player inspector, freeze stick, live inventory/ender chest inspectors, teleport picker. |
| **Staff ranks** | Four ranks, one permission each, with the usual rights. A helper cannot ban a moderator or lift an admin's ban; operators can be protected from everybody else (on by default on a new server). `/admin ranks` shows who has what. |
| **Your alerts** | Reports, punishments, lag, updates: everybody on the team chooses what they are told, `/admin alerts`. |
| **Staff notes** | Private notes about players, with a heads-up when such a player joins. |
| **Chat** | Staff chat (`/sc` or `#message`), chat lock, slow mode, clear chat. **Chat protection** against advertising, blocked words, spam and shouting - in the chat, `/msg`, on signs, in books and item names. |
| **Nick** | `/nick Notch` - play under another name and skin, in the chat, the tab list and above your head; a random nick in one click. Staff with the permission see the real name, punishments and the audit log keep it, and a nick survives rejoining and follows you through a network. |
| **Players** | Online/offline browser with search - in a network every player on every server, with server filter, send and bring - profile pages, heal/feed/fly/gamemode/speed/effects with sliders, teleports, and a **live** inventory and ender chest editor. |
| **Inventory backups** | What players carry is saved when they die, leave or change worlds. Give it back with a click - everything, only the ender chest, or a single item, even to a player who is offline. |
| **Server** | Dashboard, broadcasts (chat, title, action bar), maintenance mode with allow-list, shutdown/restart with countdown. |
| **Schedule** | Automatic messages, the nightly restart with countdown, clean-ups and more at fixed times - set up in the menu, in words instead of cron syntax. Staff can skip or postpone tonight's restart with a click. |
| **Doctor** | `/admin doctor` says what is wrong with your server and what to do about it: the database, a module that did not start, a typing mistake in the config, anybody being able to join under any name. With a report file for a GitHub issue, without passwords, addresses or player names. |
| **Worlds** | Time, weather, difficulty, spawn, world border and a full gamerule editor - per world. |
| **Whitelist** | With reasons, notes and **temporary** access that expires on its own - per server or for the whole network. |
| **Performance** | TPS/MSPT/memory dashboard, per-world stats, entity overview, staff alerts, and a careful entity clear that never touches players or protected mobs. |
| **Audit log** | Every admin action, filterable by player, module and time, with details. |
| **Switching** | `/admin import` brings bans, mutes, warnings and kicks over from LiteBans, AdvancedBan, the vanilla ban lists and EssentialsX - preview first, repeatable. |
| **Network** | Velocity/BungeeCord: every server and its players in one menu, `/admin find`, cross-server teleports and `/admin send`, network-wide bans, staff chat, alerts and audit log. Optional Velocity plugin that keeps banned players out at the proxy. |
| **Settings** | Edit every setting in-game - validated, saved with comments intact. |
| **Extensions** | A public API for other plugins - see below. Official: **Discord** (log, two-way staff chat, moderation from Discord, report buttons), **PlaceholderAPI placeholders**, **Simple Voice Chat**, **TAB**, **Vault**, **MiniMOTD**, **CoreProtect**, **WorldGuard**. |

## Requirements

- **Paper 1.21.7 - 1.21.11 or 26.1.1 - 26.4.1** (or Purpur) - one jar for
  all of them; new Paper versions are tested and added automatically.
  Spigot/CraftBukkit and Folia are not supported.
- **Java 21** or newer (Paper 26.x itself needs Java 25)
- Optional: MySQL or MariaDB - to share data between servers, and for
  [network mode](docs/user/network.md)

## Quick start

1. Download the jar from [Modrinth](https://modrinth.com/plugin/universaladmin)
   or [GitHub](https://github.com/universaladmin-mc/UniversalAdmin/releases), put it in
   `plugins/`, restart.
2. Join as an operator and type **`/admin`**.
3. Set up your team - one permission makes somebody a helper, moderator or
   admin. Start with `uarank.owner` for yourself:
   [docs/user/team.md](docs/user/team.md).
4. Optional: tweak settings in-game (`/admin` → Settings) or in
   `plugins/UniversalAdmin/config.yml`.

That's it - the database (SQLite) is created automatically.

## Most used commands

| Command | |
|---|---|
| `/admin` | Admin menu |
| `/kick`, `/ban`, `/tempban`, `/mute`, `/warn`, `/freeze` `<player> [duration] [reason]` | Punish |
| `/unban`, `/unmute`, `/unfreeze` `<player>` · `/unwarn <id>` | Pardon |
| `/punish <player> <template>` | Punish with an escalating template |
| `/history <player>` · `/checkban <player>` | Punishment history / current status |
| `/report <player> <reason>` · `/admin reports` | Reports |
| `/vanish` · `/staff` · `/sc <message>` | Staff tools |
| `/invsee` · `/endersee` · `/tphere` · `/tpto` `<player>` | Player tools |
| `/admin backups <player>` · `/admin restore <player> death` | Give lost items back |
| `/heal` · `/feed` · `/fly` · `/gm <mode>` `[player]` | Quick actions |
| `/admin maintenance on\|off` · `/broadcast <message>` | Server |
| `/admin schedule` | What the server does on its own, and when |
| `/admin doctor` | What is wrong with the server, and what to do about it |
| `/lag` · `/admin entities` | Performance |
| `/admin audit [player]` | What happened? |
| `/admin help` | Everything you may use |

Shortcuts like `/ban` can be switched off if another plugin should keep
them; `/admin ban` always works. Full reference:
[docs/user/commands.md](docs/user/commands.md).

## FAQ

**Can I use it together with EssentialsX / CMI?** Yes. If both register the
same command (e.g. `/ban`), add the labels you want to keep elsewhere to
`commands.shortcuts.disabled` - or switch UniversalAdmin's shortcuts off and
use `/admin ban`.

**LuckPerms?** Fully supported - every node shows up in LuckPerms' editor.
One permission per role: [team.md](docs/user/team.md).

**MySQL?** Set `database.type: mysql` and the connection details in
`config.yml`. See [docs/user/database.md](docs/user/database.md).

**Velocity / BungeeCord network?** Yes - install UniversalAdmin on every
server, give them one MySQL database and set `network.enabled: true`.
Optionally add the UniversalAdmin Velocity or BungeeCord plugin to the proxy. Guide:
[docs/user/network.md](docs/user/network.md).

**Folia / Spigot / Minecraft below 1.21.7?** Not supported - UniversalAdmin
targets Paper 1.21.7 and newer.

**Can I import bans from another plugin?** Yes - from LiteBans, AdvancedBan,
the vanilla ban lists and EssentialsX: `/admin import`. See
[docs/user/import.md](docs/user/import.md).

**Simple Voice Chat?** Yes, with the official UniversalAdmin Voice Chat
extension: `/voicemute`, `/chatmute`, full mutes that also reach the voice
chat, silent vanish and a staff voice group -
[docs/extensions/voicechat.md](docs/extensions/voicechat.md).

**TAB?** Yes, with the official UniversalAdmin TAB extension: nicked
players show up in an ordinary group, vanished staff and staff mode get a
marker - [docs/extensions/tab.md](docs/extensions/tab.md).

**PlaceholderAPI?** Yes, with the official UniversalAdmin Placeholders
extension: `%universaladmin_online%` (without vanished players),
`%universaladmin_muted%`, `%universaladmin_open_reports%` and more -
[docs/extensions/placeholderapi.md](docs/extensions/placeholderapi.md).

**How do I change the messages?** Copy the keys you want to change from
`plugins/UniversalAdmin/lang/reference/<language>.yml` into `lang/<language>.yml`,
then `/admin reload`. Only keep the keys you changed - everything else
updates with the plugin.

## Extensions

Other plugins can add their own modules to UniversalAdmin: `/admin`
commands, GUI pages with a menu button, buttons on player profiles, audited
actions, settings, database tables. An extension is a normal Paper plugin:

```java
UniversalAdminProvider.get().extensions().register(this, new MyModule());
```

- Developer guide: [docs/extensions/getting-started.md](docs/extensions/getting-started.md)
- Template: [examples/example-extension](examples/example-extension)
- API jars (binary, sources, javadoc) are attached to every
  [release](https://github.com/universaladmin-mc/UniversalAdmin/releases).

**Official extensions** (each in its own repository in the
[universaladmin-mc](https://github.com/universaladmin-mc) organization, all in the Modrinth collection
[UniversalAdmin](https://modrinth.com/collection/DrMT8zro)):

- **UniversalAdmin Discord** posts bans, mutes, reports, restarts and more to
  a Discord channel - with a webhook in two minutes, or as a bot with
  two-way staff chat, `/ban`, `/mute`, `/history` from Discord and report
  buttons: [docs/extensions/discord.md](docs/extensions/discord.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-discord).
- **UniversalAdmin Placeholders** adds PlaceholderAPI placeholders for
  scoreboards and tab lists:
  [docs/extensions/placeholderapi.md](docs/extensions/placeholderapi.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-placeholders).
- **UniversalAdmin Voice Chat** connects Simple Voice Chat: chat, voice or
  full mutes, vanished staff stay silent, voice status on the profile and a
  staff voice group: [docs/extensions/voicechat.md](docs/extensions/voicechat.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-voicechat).
- **UniversalAdmin TAB** makes TAB's tab list and name tags follow nicks,
  vanish and staff mode: [docs/extensions/tab.md](docs/extensions/tab.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-tab).

Also official, to download from GitHub:

- **UniversalAdmin Vault** shows a player's money and group on the profile;
  staff give, take and set money, with a reason and both balances in the audit
  log: [docs/extensions/vault.md](docs/extensions/vault.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-vault).
- **UniversalAdmin MiniMOTD** shows a maintenance text of your own in the
  server list, with the expected end and an icon, and keeps vanished staff out
  of it: [docs/extensions/minimotd.md](docs/extensions/minimotd.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-minimotd).
- **UniversalAdmin CoreProtect** answers who broke, placed, opened or took
  what, from the profile or the place of a report, and rolls back after a
  preview: [docs/extensions/coreprotect.md](docs/extensions/coreprotect.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-coreprotect).
- **UniversalAdmin WorldGuard** puts the regions into the menu and says on the
  profile who may build where, and because of which flag:
  [docs/extensions/worldguard.md](docs/extensions/worldguard.md) ·
  [source](https://github.com/universaladmin-mc/universaladmin-worldguard).

## Anonymous statistics

UniversalAdmin sends a small anonymous heartbeat (random installation id,
plugin/Minecraft/Java version, player count) so we know how many servers use
it. **Never** any IP, server name, player name, UUID, chat or world data.
Switch it off with `telemetry.enabled: false` - then no request is made at
all. Exactly what is sent: [docs/user/telemetry.md](docs/user/telemetry.md).

## Documentation

- **Server owners:** [installation](docs/user/installation.md) ·
  [commands](docs/user/commands.md) · [permissions](docs/user/permissions.md) ·
  [your team](docs/user/team.md) ·
  [configuration](docs/user/configuration.md) · [database](docs/user/database.md) ·
  [network](docs/user/network.md) · [import](docs/user/import.md) ·
  [audit log](docs/user/audit-log.md) · [telemetry](docs/user/telemetry.md)
- **Modules:** [players](docs/user/modules/players.md) ·
  [moderation](docs/user/modules/moderation.md) ·
  [staff tools](docs/user/modules/staff-tools.md) ·
  [reports](docs/user/modules/reports.md) · [chat](docs/user/modules/chat.md) ·
  [inventory backups](docs/user/modules/backups.md) ·
  [server](docs/user/modules/server.md) · [worlds](docs/user/modules/worlds.md) ·
  [whitelist](docs/user/modules/whitelist.md) ·
  [performance](docs/user/modules/performance.md) ·
  [settings](docs/user/modules/settings.md)
- **Developers:** [architecture](ARCHITECTURE.md) ·
  [extensions](docs/extensions/getting-started.md) ·
  [development rules](docs/development/architecture-rules.md) ·
  [ADRs](docs/architecture/decisions/) · [contributing](CONTRIBUTING.md)
- [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md)

## Support and contributing

Found a bug or have an idea? Open an
[issue](https://github.com/universaladmin-mc/UniversalAdmin/issues) - please include
your Paper and UniversalAdmin version (`/admin status`). Pull requests are
welcome: [CONTRIBUTING.md](CONTRIBUTING.md). Security issues: please report
privately, see [SECURITY.md](SECURITY.md).

## License

[GNU GPL v3.0 or later](LICENSE) - free for every server, commercial ones
included. The extension API ([`api/`](api/LICENSE)) and the example
extension stay under the Apache License 2.0, so extensions can use any
license. Versions up to 1.4.0 were released under Apache-2.0. Details:
[docs/release/licensing.md](docs/release/licensing.md).
