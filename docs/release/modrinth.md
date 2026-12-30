# Modrinth Page

Source of truth for the `universaladmin` Modrinth project (id `wGP5uSse`).
The official extensions have projects of their own - see
[modrinth-extensions.md](modrinth-extensions.md). The ones listed on Modrinth
belong in the collection
[UniversalAdmin](https://modrinth.com/collection/DrMT8zro).
Edit here first, then copy into Modrinth. Versions are uploaded
automatically by `release.yml` - see [releasing.md](releasing.md#modrinth);
everything on this page (texts, gallery, links) is maintained by hand.

## Metadata

| Field | Value |
|---|---|
| Name | UniversalAdmin |
| Slug | `universaladmin` |
| Summary | see below |
| Categories | Management, Utility (additional: Social) |
| Environment | Server-side only |
| Loaders | Paper, Purpur (plugin); Velocity (the `-velocity` versions); BungeeCord, Waterfall (the `-bungee` versions) |
| Game versions | everything in [`supported-versions.txt`](../../supported-versions.txt) - set by `release.yml`, extended by `compatibility.yml` |
| License | GPL-3.0-or-later (from 1.5.0; up to 1.4.0 Apache-2.0) |
| Icon | `assets/icon.png` |
| Source | https://github.com/universaladmin-mc/UniversalAdmin |
| Issues | https://github.com/universaladmin-mc/UniversalAdmin/issues |
| Wiki | https://universaladmin-mc.github.io/UniversalAdmin/ |
| Discord | none - only list one once it exists |

## Summary

> Free admin plugin for Paper servers and Velocity or BungeeCord networks: punishments, reports, staff ranks, staff mode, vanish, chat protection, inventory backups, scheduled restarts and an audit log, in menus and commands.

## Description

Paste everything between the lines into Modrinth's description editor.

The statistics badges come from `img.shields.io` on purpose: Modrinth shows
images from there directly, so the numbers refresh every ten minutes
(`cacheSeconds=600`). Images from hosts outside its allow-list, such as our
own statistics server, go through `wsrv.nl` with a one-year cache, and a
`wsrv.nl` link of our own refreshes at most daily.

An extension without a public page on Modrinth is linked to GitHub, at the top
and in the table. Once its page is approved, change both links.

---

[![Servers](https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Ftelemetry.0nicki.de%2Fv1%2Fstats%3Fplugin%3Duniversaladmin&query=%24.total.servers&label=servers&color=brightgreen&cacheSeconds=600)](https://telemetry.0nicki.de/?plugin=universaladmin)
[![Players](https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Ftelemetry.0nicki.de%2Fv1%2Fstats%3Fplugin%3Duniversaladmin&query=%24.total.players&label=players&color=blue&cacheSeconds=600)](https://telemetry.0nicki.de/?plugin=universaladmin)

UniversalAdmin is a free all-in-one admin plugin for Paper servers. Your team looks after players, punishments, reports, the chat, worlds and the server itself in one menu, `/admin`, or with commands, and every admin action is in one audit log. It runs on a single server or a whole Velocity or BungeeCord network and needs no other plugin.

Free extensions connect it with [TAB](https://modrinth.com/plugin/universaladmin-tab), [Simple Voice Chat](https://modrinth.com/plugin/universaladmin-voicechat), [Discord](https://github.com/universaladmin-mc/universaladmin-discord), [PlaceholderAPI](https://github.com/universaladmin-mc/universaladmin-placeholders), [Vault](https://github.com/universaladmin-mc/universaladmin-vault), [CoreProtect](https://github.com/universaladmin-mc/universaladmin-coreprotect), [WorldGuard](https://github.com/universaladmin-mc/universaladmin-worldguard) and [MiniMOTD](https://github.com/universaladmin-mc/universaladmin-minimotd).

## What it does

- **Punishments:** kick, ban, IP ban, mute, warn and freeze, bans and mutes also for a time. Templates go one step further each time: `/punish Steve spam` warns first and mutes the next time. Every punishment has a number, a place in the history and room for notes.
- **Reports:** players type `/report`, staff get a message they can click. They claim, resolve or reject the report and teleport to where it was made.
- **Staff ranks:** helper, moderator, admin and owner. One permission each brings the usual rights, and nobody can act against somebody of the same or a higher rank.
- **Staff tools:** vanish, godmode, and a staff mode with tools in the hotbar for inspecting, freezing and teleporting. Your own inventory comes back afterwards, also after a crash.
- **Alerts:** everybody on the team chooses what they are told: reports, punishments, lag, updates and more.
- **Chat:** staff chat, chat lock, slow mode, clearing the chat. The chat protection stops advertising, blocked words, spam and shouting, also on signs, in books and in item names.
- **Nick:** staff play under another name and skin. Punishments and the audit log keep the real name, and staff with the permission see it.
- **Players:** everybody who is or was on the server, with search. Heal, feed, fly, gamemode, speed, effects, teleports, and the inventory and ender chest, which you can edit while the player uses them.
- **Inventory backups:** what players carry is saved when they die, leave, join or change worlds. Give back everything, the ender chest or a single item, also to somebody who is offline.
- **Server:** announcements in the chat, as a title or in the action bar, maintenance with a list of who may join, restart and shutdown with a countdown.
- **Schedule:** restarts, messages, clean-ups and more at fixed times, planned in the menu without cron syntax. Staff can skip or postpone tonight's restart with a click.
- **Worlds:** time, weather, difficulty, spawn, world border and all gamerules, for each world.
- **Whitelist:** with reasons, notes and access that ends by itself, for one server or the whole network.
- **Performance:** TPS, tick time, memory and entities, alerts when the server is slow, and an entity clear that spares players, villagers, pets and everything named.
- **Doctor:** `/admin doctor` says what is wrong with your server and what to do about it, from the database to a typing mistake in the config.
- **Audit log:** who banned whom, who changed which gamerule, who edited whose inventory. Filter by staff member, module and time.

The modules you do not need can be switched off. Menus and messages are in English and German, in the language of each player's game, and every text can be changed.

## Extensions

Each one is a free plugin of its own that goes into `plugins/` beside UniversalAdmin. Those on Modrinth are in [one collection](https://modrinth.com/collection/DrMT8zro).

| Extension | What it adds |
|---|---|
| [UniversalAdmin TAB](https://modrinth.com/plugin/universaladmin-tab) | TAB's tab list and name tags follow nicks, vanish and staff mode |
| [UniversalAdmin Voice Chat](https://modrinth.com/plugin/universaladmin-voicechat) | Mutes in Simple Voice Chat, silent vanish, a voice group for staff |
| [UniversalAdmin Discord](https://github.com/universaladmin-mc/universaladmin-discord) | Admin actions in Discord; as a bot also staff chat both ways, commands and report buttons |
| [UniversalAdmin Placeholders](https://github.com/universaladmin-mc/universaladmin-placeholders) | Placeholders for PlaceholderAPI, such as the online count without vanished players |
| [UniversalAdmin Vault](https://github.com/universaladmin-mc/universaladmin-vault) | A player's money and group on the profile; staff give, take and set money |
| [UniversalAdmin CoreProtect](https://github.com/universaladmin-mc/universaladmin-coreprotect) | Who broke, placed or took what, from a profile or a report, and rollbacks with a preview |
| [UniversalAdmin WorldGuard](https://github.com/universaladmin-mc/universaladmin-worldguard) | Regions in the menu, and why a player cannot build somewhere |
| [UniversalAdmin MiniMOTD](https://github.com/universaladmin-mc/universaladmin-minimotd) | A maintenance text of your own in the server list, with the expected end |

You can write your own: [Writing an extension](https://universaladmin-mc.github.io/UniversalAdmin/extensions/getting-started/)

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1, one jar for all of them |
| Java | the one your Paper version needs (21 or newer) |
| Database | none to set up (SQLite); MySQL or MariaDB for a network |
| Proxy, for a network | Velocity 3.4 or newer, BungeeCord or Waterfall for 1.21 or newer |

Every listed version is started and tried before it is added; new Minecraft versions are tested every week. The tests with real game clients run on 1.21.7, 1.21.11 and 26.4.1. Two servers that share a database are tested with MySQL 8.4 and MariaDB 11.8 on 1.21.11; a real Velocity or BungeeCord proxy is not part of these tests. Purpur is built on Paper and can run it, too, but is not tested. Spigot, CraftBukkit, Folia and versions below 1.21.7 are not supported.

## Installation

1. Put the jar into `plugins/` and restart the server.
2. Join as an operator and type `/admin`.
3. Set up [your team](https://universaladmin-mc.github.io/UniversalAdmin/user/team/). One permission makes somebody a helper, moderator or admin; give yourself `uarank.owner` first.
4. Look through the settings, in `/admin` → **Settings** or in `plugins/UniversalAdmin/config.yml`.

New versions are downloaded on their own and used from the next restart on. Before that, the settings and the SQLite database are copied. `update.auto-download: false` switches the download off; `/admin update` does it by hand.

**Coming from another plugin?** `/admin import` brings over bans, mutes, warnings and kicks from LiteBans, AdvancedBan, the vanilla ban lists and EssentialsX, with a preview first. [Import guide](https://universaladmin-mc.github.io/UniversalAdmin/user/import/)

## Networks

Install UniversalAdmin on every server behind the proxy, give them one MySQL or MariaDB database and set `network.enabled: true`. Then

- the menu shows every server and every player of the network;
- `/admin find Steve` says where somebody is, `/admin tp Steve` takes you there;
- bans, mutes, warnings, kicks and freezes count on every server at once;
- staff chat, reports and alerts reach your team on every server;
- maintenance and whitelist work for one server or for all of them;
- there is one audit log.

The plugins for Velocity and BungeeCord are optional: they are the versions ending in `-velocity` and `-bungee` on this page. They turn banned players away at the proxy, before they reach a server. [Network guide](https://universaladmin-mc.github.io/UniversalAdmin/user/network/)

## Commands

The ones used most. `/admin help` lists what you may use, the [command reference](https://universaladmin-mc.github.io/UniversalAdmin/user/commands/) has all of them.

| Command | What it does |
|---|---|
| `/admin` | Opens the menu |
| `/kick`, `/ban`, `/tempban`, `/mute`, `/warn`, `/freeze` | Punish: `/ban Steve 7d griefing` |
| `/punish <player> <template>` | The next step of a punishment template |
| `/history <player>`, `/checkban <player>` | What there was, and what is in force |
| `/report <player> <reason>`, `/admin reports` | Report somebody, look after reports |
| `/vanish`, `/staff`, `/sc <message>` | Vanish, staff mode, staff chat |
| `/invsee <player>`, `/tpto <player>` | Their inventory, a teleport to them |
| `/admin restore <player> death` | Gives back what a player lost when they died |
| `/admin schedule` | What the server does on its own, and when |
| `/admin doctor` | What is wrong with the server |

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

Every action also has a permission of its own. Without a permission plugin operators have them. [All permissions](https://universaladmin-mc.github.io/UniversalAdmin/user/permissions/)

## Good to know

- **Another plugin has `/ban`, too**, such as EssentialsX or CMI? Add the commands it should keep to `commands.shortcuts.disabled`. `/admin ban` always works.
- **After an update** nothing changes what your players or your team may do. The chat protection and the protection of operators are on for a new server and off on one that is updated, until you switch them on.
- **Alt detection** is off until you want it. It stores keyed hashes of the addresses, never the addresses themselves.
- **What vanish cannot hide:** the sounds a vanished player makes, and the player count of a proxy.

## Usage statistics

UniversalAdmin reports anonymous usage statistics every 30 to 45 minutes: a random installation id, the versions of the plugin, Minecraft and Java, and the number of online and maximum players. Since 2.6 it reports the same for each of its extensions listed above, one by one and with another random id. No names, no chat, no addresses, no list of plugins. `telemetry.enabled: false` in the `config.yml` switches all of it off. [Exactly what is sent](https://universaladmin-mc.github.io/UniversalAdmin/user/telemetry/)

## Links

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/) ·
[Source code](https://github.com/universaladmin-mc/UniversalAdmin) ·
[Bugs and ideas](https://github.com/universaladmin-mc/UniversalAdmin/issues) ·
[Changelog](https://github.com/universaladmin-mc/UniversalAdmin/blob/main/CHANGELOG.md)

`/admin doctor report` writes a file you can attach to a report, without passwords, addresses or player names.

---

## Gallery

Screenshots from a real game, 1920×1080 PNG, no resource pack, nothing drawn on
top. In this order, the first one is the title picture; a description says only
what the picture shows:

1. **Everything in one menu** - Type /admin: players, reports, inventory
   backups, the server and the settings are one click away.
2. **Players at a glance** - History, notes, inventory, punishments and help
   for one player, all on one page.
3. **Punish with one form** - Reason and duration together: choose one of the
   usual ones or write your own.
4. **Find every punishment** - Bans, mutes, kicks and warnings in one list,
   each with its number, reason and who gave it. Filter and search are below.
5. **One page per report** - Both players, the way to them, punishing and
   closing the report - all on one page.
6. **Staff see each other** - Willow is in staff mode, and the team still sees
   Willow in the world and in the list.
7. **Players do not** - The same moment for a player: Willow is neither in the
   world nor in the list.
8. **Give lost items back** - What somebody carried when they died, with the
   time, the place and the cause - and the buttons that restore it.
9. **A doctor for the server** - Says what is wrong with your server and what
   to do about it, the worst first.
10. **Chat protection** - Rules against advertising, spam, capital letters and
    blocked words. Each can be switched, and says how it reacts.
11. **A ban with a number** - The ban screen says why and until when, with the
    number of the ban and a line of your own.
12. **Maintenance, seen from outside** - The server list tells players about it
    before they try to join, with a text of your own.
13. **Frozen, and who did it** - Staff see above a frozen player who froze
    them, and for how long.
14. **Update from the menu** - UniversalAdmin and its extensions: green is up to
    date, yellow has a new version. A click installs only that one.

## Version uploads

Automatic - every GitHub release uploads three Modrinth versions with the
changelog section as notes:

- `<v>` - `universaladmin-core-<v>.jar`, loaders Paper and Purpur, every
  game version in `supported-versions.txt`;
- `<v>-velocity` - `universaladmin-velocity-<v>.jar`, loader Velocity;
- `<v>-bungee` - `universaladmin-bungee-<v>.jar`, loaders BungeeCord and
  Waterfall.

The type is derived from the version (`1.1.0` -> release, `-beta`/`-rc` ->
beta, `-alpha` -> alpha). When a new Paper version passes the weekly
compatibility check, it is added to the newest release of each of them
(see [releasing.md](releasing.md#compatibility)).
