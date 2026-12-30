# Modrinth Pages of the Official Extensions

Source of truth for the Modrinth projects of the official extensions.
Edit here first, then copy into Modrinth. Versions are uploaded by each
extension repository's own `release.yml` on a `v*` tag (see
[releasing.md](releasing.md#modrinth));
texts, icons and gallery are maintained by hand. The listed projects belong in
the Modrinth collection "UniversalAdmin".

## UniversalAdmin Discord

| Field | Value |
|---|---|
| Name | UniversalAdmin Discord |
| Slug | `universaladmin-discord` |
| Categories | Management, Social, Utility |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · same as UniversalAdmin (set by `release.yml`) |
| License | GPL-3.0-or-later (from 1.5.0; up to 1.4.0 Apache-2.0) |
| Icon | `assets/icon-discord.png` |
| Links | Source and issues: `universaladmin-mc/universaladmin-discord`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/discord/ |

### Summary

> UniversalAdmin in Discord: admin actions as embeds, two-way staff chat, /ban, /mute and /history from Discord, and reports with buttons.

### Description

---

# UniversalAdmin Discord

The official Discord extension for
[UniversalAdmin](https://modrinth.com/plugin/universaladmin) - your staff
team's work in Discord.

## Two modes

**Webhook** - paste a webhook URL, done: bans, mutes, warnings, reports,
restarts, maintenance and whitelist changes appear in a channel as tidy
embeds.

**Bot** - everything above, plus:

- 💬 **Staff chat both ways** - `/sc` in game shows up in Discord, and what
  your team writes in the staff channel shows up in game.
- 🔨 **Moderate from Discord** - `/ban`, `/mute`, `/kick`, `/warn`,
  `/punish` with UniversalAdmin's escalating punishment templates, `/unban`,
  `/unmute`, `/history`, `/check`, `/find`, and `/ua` for any other admin
  command - with player name completion.
- 📣 **Reports with buttons** - every new report appears with **Claim**,
  **Resolve** and **Reject**; the card follows the report's status.

## Safe by design

- Discord roles map to UniversalAdmin permissions: a moderator role that
  may mute but not ban can `/mute` but not `/ban`.
- Everything from Discord runs through the same checks and the same audit
  log as in game, as `Discord:<name>`.
- No pings, ever: mentions are switched off, and text from the game cannot
  format Discord messages.
- Discord traffic never runs on the server's main thread.

## Requirements

- [UniversalAdmin](https://modrinth.com/plugin/universaladmin) of the same
  version.
- Bot mode: a Discord application with a bot token
  ([setup guide](https://github.com/universaladmin-mc/UniversalAdmin/blob/main/docs/extensions/discord.md#bot-mode)).
  On the first start the server downloads the Discord library (about
  20 MB) once.

[Setup guide](https://github.com/universaladmin-mc/UniversalAdmin/blob/main/docs/extensions/discord.md) ·
[Source](https://github.com/universaladmin-mc/universaladmin-discord) ·
[Issues](https://github.com/universaladmin-mc/universaladmin-discord/issues)

---

## UniversalAdmin Placeholders

| Field | Value |
|---|---|
| Name | UniversalAdmin Placeholders |
| Slug | `universaladmin-placeholders` |
| Categories | Utility, Management |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · same as UniversalAdmin (set by `release.yml`) |
| License | GPL-3.0-or-later (from 1.5.0; up to 1.4.0 Apache-2.0) |
| Icon | `assets/icon-placeholders.png` |
| Links | Source and issues: `universaladmin-mc/universaladmin-placeholders`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/placeholderapi/ |

### Summary

> PlaceholderAPI placeholders for UniversalAdmin: online count without vanished players, mutes, warnings, open reports, maintenance and network counts.

### Description

---

# UniversalAdmin Placeholders

The official [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi)
extension for [UniversalAdmin](https://modrinth.com/plugin/universaladmin) -
put your admin data on scoreboards, tab lists, chat formats and holograms.

## Highlights

- `%universaladmin_online%` - the online count **without vanished
  players**, so your tab list never gives a vanished moderator away.
- `%universaladmin_staff_online%` - visible staff online.
- `%universaladmin_muted%`, `_mute_reason`, `_mute_remaining` - show a
  muted player how long is left.
- `%universaladmin_warnings%`, `_punishments` - per player.
- `%universaladmin_open_reports%`, `_maintenance` - for staff scoreboards.
- `%universaladmin_vanished%`, `_staffmode`, `_frozen`, `_godmode`.
- Networks: `%universaladmin_server%`, `_network_online`,
  `_network_servers`, `_network_online_<server>` - vanished players are
  not counted there either.

All values come from memory - safe for scoreboards that update every tick.
No `/papi ecloud` download needed.

## Requirements

- [UniversalAdmin](https://modrinth.com/plugin/universaladmin) 1.3 or newer
  (Placeholders 1.2 works with UniversalAdmin 1.2).
- [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi).

[Every placeholder](https://github.com/universaladmin-mc/UniversalAdmin/blob/main/docs/extensions/placeholderapi.md) ·
[Source](https://github.com/universaladmin-mc/universaladmin-placeholders) ·
[Issues](https://github.com/universaladmin-mc/universaladmin-placeholders/issues)

---

## UniversalAdmin Voice Chat

Project id `HEMFEpG6`, set as the repository variable `MODRINTH_VOICECHAT_ID` -
the core's `compatibility.yml` adds new game versions through that variable.

| Field | Value |
|---|---|
| Name | UniversalAdmin Voice Chat |
| Slug | `universaladmin-voicechat` |
| Categories | Management, Social, Utility |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · same as UniversalAdmin (set by `release.yml`) |
| License | GPL-3.0-or-later |
| Icon | `assets/icon-voicechat.png` |
| Links | Source: `universaladmin-mc/universaladmin-voicechat`; issues: `universaladmin-mc/UniversalAdmin`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/voicechat/ |
| Dependencies | UniversalAdmin (required), Simple Voice Chat (required) - set by `release.yml` |

### Summary

> UniversalAdmin extension for Simple Voice Chat: mute players in the chat, the voice chat or both, silent vanish, and a voice group for staff.

### Description

---

UniversalAdmin's mutes and vanish count in [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat), too: mute players in the chat, the voice chat or both, keep vanished staff silent, and give your staff a voice group of their own.

An official extension for [UniversalAdmin](https://modrinth.com/plugin/universaladmin), the free all-in-one admin plugin for Paper.

## What it does

- **Three kinds of mute:** `/mute` silences a player everywhere, `/chatmute` only in the chat, `/voicemute` only in the voice chat. The punish menu and the punishment templates know all three, and a muted player is told why nobody hears them.
- **Silent vanish:** nobody hears vanished staff, whose voice would give them away.
- **Staff voice group:** `/admin voicegroup` joins a hidden group. Its members hear only each other, and nobody else hears them.
- **Voice status on the profile:** whether a player has the mod, is connected, and which group they are in. A click takes them out of it.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1 |
| Java | the one your Paper version needs (21 or newer) |
| UniversalAdmin | 1.5 or newer |
| Simple Voice Chat | 2.5 or newer, the plugin for Paper |

Tried on Paper 1.21.11 with Simple Voice Chat 2.6.25 and on 26.4.1 with 2.6.28. Purpur is built on Paper and can run it, too, but is not tested. Spigot, CraftBukkit and Folia are not supported.

## Installation

1. Put the jar next to UniversalAdmin and Simple Voice Chat into `plugins/`.
2. Restart the server. `/admin modules` lists the extension.

It has to be a restart: Simple Voice Chat only takes in extensions while it starts. In a network, install it on every server where players talk. Mutes count on all of them at once.

UniversalAdmin 1.6 or newer looks for new versions of the extension along with its own.

## Commands

| Command | What it does |
|---|---|
| `/mute <player> [duration] [reason]` | Mutes in the chat and the voice chat |
| `/chatmute <player> [duration] [reason]` | Mutes in the chat only |
| `/voicemute <player> [duration] [reason]` | Mutes in the voice chat only |
| `/unmute <player>` | Lifts every kind of mute |
| `/admin voicegroup`, `/voicegroup` | Joins the staff voice group, or leaves it |

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `universaladmin.voicechat.staffgroup` | operators | Joining the staff voice group |
| `universaladmin.voicechat.manage` | operators | Seeing the voice status on profiles, taking players out of a group |

With UniversalAdmin 2.6 or newer the [staff ranks](https://universaladmin-mc.github.io/UniversalAdmin/user/team/#in-the-extensions) bring them along: helpers join the staff voice group, moderators have both. On an updated server that starts once `ranks.rights-version` is `"2.6"`. Before that, give them out with your permission plugin.

The mutes use UniversalAdmin's own permissions, `universaladmin.moderation.mute` and `.tempmute`.

## Settings

In `/admin` → **Settings** → **voicechat**, or under `voicechat:` in UniversalAdmin's `config.yml`.

| Setting | Default | Meaning |
|---|---|---|
| `voicechat.silence-vanished` | `true` | Nobody hears vanished staff, except in the staff voice group |
| `voicechat.notices` | `true` | Muted and vanished players who talk are told in the action bar |
| `voicechat.staff-group-name` | `Staff` | The name of the staff voice group |

## Links

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/extensions/voicechat/) ·
[Source code](https://github.com/universaladmin-mc/universaladmin-voicechat) ·
[Bugs and ideas](https://github.com/universaladmin-mc/UniversalAdmin/issues) ·
[Changelog](https://github.com/universaladmin-mc/universaladmin-voicechat/blob/main/CHANGELOG.md)

---

## UniversalAdmin TAB

Project id: set as the repository variable `MODRINTH_PROJECT_ID` of
`universaladmin-mc/universaladmin-tab` (its `release.yml` reads it) and as
`MODRINTH_TAB_ID` of the core repository (`compatibility.yml` adds new game
versions through it).

| Field | Value |
|---|---|
| Name | UniversalAdmin TAB |
| Slug | `universaladmin-tab` |
| Categories | Management, Utility |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · same as UniversalAdmin (set by `release.yml`) |
| License | GPL-3.0-or-later |
| Icon | `assets/icon-tab.png` |
| Links | Source: `universaladmin-mc/universaladmin-tab`; issues: `universaladmin-mc/UniversalAdmin`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/tab/ |
| Dependencies | UniversalAdmin (required), TAB (required) - set by `release.yml` |

### Summary

> UniversalAdmin extension for TAB: the tab list and name tags follow nicks, vanish and staff mode.

### Description

---

The tab list and the name tags of [TAB](https://modrinth.com/plugin/tab-was-taken) follow UniversalAdmin's nicks, vanish and staff mode, so they do not give your staff away.

An official extension for [UniversalAdmin](https://modrinth.com/plugin/universaladmin), the free all-in-one admin plugin for Paper.

## What it does

- **Nicks:** a nicked admin would still carry the prefix of their rank and stand at the top of the list. The extension shows them in an ordinary TAB group, under the nick, with the name tag to match.
- **Vanish:** TAB treats vanished players as vanished, in its player counts, layouts and name tags. Staff who see them get ` [V]` behind the name.
- **Staff mode:** ` [Staff]` behind the name of players in staff mode.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1 |
| Java | the one your Paper version needs (21 or newer) |
| UniversalAdmin | 1.7 or newer |
| TAB | 6 or newer |

Tried on Paper 1.21.11 and 26.4.1 with TAB 6.3.0. Purpur is built on Paper and can run it, too, but is not tested. Spigot, CraftBukkit and Folia are not supported.

## Installation

1. Put the jar next to UniversalAdmin and TAB into `plugins/`.
2. Restart the server. `/admin modules` lists the extension.

In a network, install it on every server that has TAB. It does not run on the proxy.

UniversalAdmin 1.6 or newer looks for new versions of the extension along with its own.

## Settings

In `/admin` → **Settings** → **tab**, or under `tab:` in UniversalAdmin's `config.yml`.

| Setting | Default | Meaning |
|---|---|---|
| `tab.nick-group` | `default` | The TAB group nicked players are shown in; empty: their own |
| `tab.vanish-marker` | ` &7[V]` | Behind the name of vanished players; empty: none |
| `tab.staff-mode-marker` | ` &c[Staff]` | Behind the name of players in staff mode; empty: none |
| `tab.markers-on-name-tags` | `true` | The markers also stand on the name tag |

There are no commands and no permissions.

## Good to know

- Values for a single player in TAB's `users.yml` win over the group for nicks. Do not give staff who use nicks a prefix there.
- To let staff see vanished players in TAB's own features, give them TAB's permission `tab.seevanished`.
- The extension only changes values it has set itself. Your TAB configuration stays as it is.

## Links

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/extensions/tab/) ·
[Source code](https://github.com/universaladmin-mc/universaladmin-tab) ·
[Bugs and ideas](https://github.com/universaladmin-mc/UniversalAdmin/issues) ·
[Changelog](https://github.com/universaladmin-mc/universaladmin-tab/blob/main/CHANGELOG.md)

---

## UniversalAdmin Vault

| Field | Value |
|---|---|
| Name | UniversalAdmin Vault |
| Slug | `universaladmin-vault` |
| Categories | Management, Economy, Utility |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · same as UniversalAdmin |
| License | GPL-3.0-or-later |
| Icon | `assets/icon-vault.png` |
| Links | Source: `universaladmin-mc/universaladmin-vault`; issues: `universaladmin-mc/UniversalAdmin`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/vault/ |
| Dependencies | UniversalAdmin (required); Vault is not on Modrinth |

### Summary

> UniversalAdmin extension for Vault: money and group on a player's profile, and staff can give, take and set money, with the reason and both balances in the audit log.

### Description

---

A player's money and group on their profile in UniversalAdmin, and an answer to "who gave them that much money, and why?". It works with whatever economy and permission plugin uses [Vault](https://www.spigotmc.org/resources/vault.34315/).

An official extension for [UniversalAdmin](https://modrinth.com/plugin/universaladmin), the free all-in-one admin plugin for Paper.

## What it does

- **On the profile:** balance, group and prefix of a player, online or not. If there is no economy plugin, or it does not answer, the profile says so.
- **Give, take and set money:** from the menu or with a command, each with a permission of its own. Large amounts are asked about first, nobody ends up below zero unless you allow it, and staff only reach players their rank lets them act against.
- **In the audit log:** who, how much, why, and the balance before and after. The money page of a player lists the last changes by staff.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1 |
| Java | the one your Paper version needs (21 or newer) |
| UniversalAdmin | 2.3 or newer |
| Vault | 1.7 or newer |
| Economy plugin | any that works with Vault, e.g. EssentialsX |
| Permission plugin | not required; any that works with Vault and has groups, e.g. LuckPerms |

Tried on Paper 1.21.7, 1.21.11 and 26.4.1 with Vault 1.7.3 and EssentialsX 2.22.1; not yet with LuckPerms. Purpur is built on Paper and can run it, too, but is not tested. Spigot, CraftBukkit and Folia are not supported.

## Installation

1. Put the jar next to UniversalAdmin, Vault and your economy plugin into `plugins/`.
2. Restart the server. `/admin modules` lists the extension.

UniversalAdmin looks for new versions of the extension along with its own.

## Commands

| Command | What it does |
|---|---|
| `/admin money <player>` | Opens the money page; the console gets balance, group and prefix |
| `/admin money <player> give <amount> [reason]` | Adds to the balance |
| `/admin money <player> take <amount> [reason]` | Subtracts from it |
| `/admin money <player> set <amount> [reason]` | Makes it this amount |

`/money` and `/eco` stay with your economy plugin. In the menu, all of this is behind **Money & group** on a player's profile.

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `universaladmin.vault.view` | operators, and everybody with `universaladmin.players.view` | Seeing balance, group and prefix |
| `universaladmin.vault.give` | operators | Giving money |
| `universaladmin.vault.take` | operators | Taking money |
| `universaladmin.vault.set` | operators | Setting a balance |

With UniversalAdmin 2.6 or newer the [staff ranks](https://universaladmin-mc.github.io/UniversalAdmin/user/team/#in-the-extensions) bring them along, but only owners change a balance. On an updated server that starts once `ranks.rights-version` is `"2.6"`. Before that, give them out with your permission plugin.

## Settings

In `/admin` → **Settings** → **vault**, or under `vault:` in UniversalAdmin's `config.yml`.

| Setting | Default | Meaning |
|---|---|---|
| `vault.confirm-above` | `10000` | Asks before more money than this is given, taken or set at once; `0` never asks |
| `vault.require-reason` | `false` | No change without a reason |
| `vault.allow-debt` | `false` | Staff can take more than a player has, if the economy plugin allows it |
| `vault.timeout` | `5s` | How long to wait for the economy or permission plugin |

## Good to know

- The economy plugin has the last word: its limits stay in force, and its reason for refusing is shown.
- Amounts that can be read in two ways, such as `1.000` or `10 000`, are refused rather than guessed.
- Groups are only shown. To change them, use your permission plugin.
- There is no list of the richest players, no banks and no second currency: Vault does not offer the first, and the others are left out.

## Links

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/extensions/vault/) ·
[Source code](https://github.com/universaladmin-mc/universaladmin-vault) ·
[Bugs and ideas](https://github.com/universaladmin-mc/UniversalAdmin/issues) ·
[Changelog](https://github.com/universaladmin-mc/universaladmin-vault/blob/main/CHANGELOG.md)

---

## UniversalAdmin CoreProtect

| Field | Value |
|---|---|
| Name | UniversalAdmin CoreProtect |
| Slug | `universaladmin-coreprotect` |
| Categories | Management, Utility |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · 1.21.7 to 26.3, CoreProtect does not start on 26.4 |
| License | GPL-3.0-or-later |
| Icon | `assets/icon-coreprotect.png` |
| Links | Source: `universaladmin-mc/universaladmin-coreprotect`; issues: `universaladmin-mc/UniversalAdmin`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/coreprotect/ |
| Dependencies | UniversalAdmin and CoreProtect (required) |

### Summary

> UniversalAdmin extension for CoreProtect: see who broke, placed, opened or took what, from a profile or a report, and roll it back after a preview.

### Description

---

Who broke, placed, opened or took what: [CoreProtect](https://modrinth.com/plugin/coreprotect) answers it in UniversalAdmin's menu, from a player's profile or from the place of a report. Rollbacks show a preview first and can be taken back with a click.

An official extension for [UniversalAdmin](https://modrinth.com/plugin/universaladmin), the free all-in-one admin plugin for Paper.

## What it does

- **"What did they do?"** on a player's profile: blocks broken and placed, creatures killed, containers opened, items taken out and put in, newest first. Filters for the kind, the time and the place; a click teleports you there.
- **"What happened there?"** on the page of a report: who did what around that place, not only the player who was reported.
- **Rollback and restore:** a form for player, time and radius, then a preview: how many blocks come back and vanish, of which kinds, where, and how many of them other players have changed since. Nobody can start one without having seen it, and a second question follows if something would be lost for good: what other players built there since, or what is in chests and frames, on armor stands, on signs and the like.
- **After a ban for griefing,** whoever banned gets a line in the chat to look up what the player did or to fill in a rollback. Nothing happens on its own.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1 |
| Java | the one your Paper version needs (21 or newer) |
| UniversalAdmin | 2.4 or newer |
| CoreProtect | 25.0 or newer, with `api-enabled: true` in its `config.yml`, which is the default |

Tried with CoreProtect 25.0 on Paper 1.21.11 and 26.3, with DuckDB and with SQLite. MySQL and ClickHouse are not tested. CoreProtect 25.0 does not start on 26.4 yet. Purpur is built on Paper and can run it, too, but is not tested. Spigot, CraftBukkit and Folia are not supported.

## Installation

1. Put the jar next to UniversalAdmin and CoreProtect into `plugins/`.
2. Restart the server. `/admin modules` lists the extension.

UniversalAdmin looks for new versions of the extension along with its own.

## Commands

| Command | What it does |
|---|---|
| `/admin blocks` | The menu: look up, roll back, and take back earlier rollbacks |
| `/admin blocks <player> [time]` | What a player did, e.g. `/admin blocks Nick 3d`; also `#tnt`, `#fire` and others |
| `/admin blocks here [radius] [time]` | What happened around you |
| `/admin blocks rollback [player]` | The form for a rollback |
| `/admin blocks restore [player]` | The form for a restore |
| `/admin blocks undo [number]` | The preview of taking back a rollback, by default the last one |

They work in the game, not on the console. `/co` stays CoreProtect's own command.

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `universaladmin.coreprotect.lookup` | operators | Seeing broken and placed blocks and kills |
| `universaladmin.coreprotect.containers` | operators | Also seeing opened containers and items taken out or put in |
| `universaladmin.coreprotect.teleport` | operators | Teleporting to an entry |
| `universaladmin.coreprotect.rollback` | operators | Rolling back and restoring what one player did |
| `universaladmin.coreprotect.rollback.everybody` | operators | The same without naming a player, and for causes such as `#tnt` |

With UniversalAdmin 2.6 or newer the [staff ranks](https://universaladmin-mc.github.io/UniversalAdmin/user/team/#in-the-extensions) bring them along: helpers look up blocks and kills, moderators also look into containers and teleport, admins also roll back what one player did, owners have all of them. On an updated server that starts once `ranks.rights-version` is `"2.6"`. Before that, give them out with your permission plugin.

The ranks count for rollbacks, too: whoever may not act against somebody cannot roll back their blocks either.

## Settings

In `/admin` → **Settings** → **coreprotect**, or under `coreprotect:` in UniversalAdmin's `config.yml`. The most important ones:

| Setting | Default | Meaning |
|---|---|---|
| `coreprotect.rollback.max-time` | `7d` | How far back a rollback or restore may go |
| `coreprotect.rollback.max-radius` | `50` | How far it may reach, in blocks to each side |
| `coreprotect.rollback.max-entries` | `20000` | How many entries of the log it may be about |
| `coreprotect.after-ban.offer` | `true` | Offers a lookup after a ban for griefing |

## Good to know

- Rollbacks are about blocks only. Chests, frames and armor stands come back empty; the preview has a button that puts CoreProtect's own command for the items into your chat.
- Contents are lost as soon as one entry of the log takes away what they are in, also a chest that is there again at the end and the other half of a double chest. The second question says in how many places that is so.
- Lookups run in the background. A rollback changes the world on the main thread, as with CoreProtect's own command: a very large one can be felt for a moment.
- A lookup shows what the log has, also what vanished staff did and where. Give `universaladmin.coreprotect.lookup` only to staff who may know that.
- What somebody did under a nick is in the log under the nick: look up both names.
- Chat messages, commands and the texts of signs are in CoreProtect's log, too, but are never shown here.
- CoreProtect is a separate plugin with a license of its own; nothing of it is in this jar.

## Links

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/extensions/coreprotect/) ·
[Source code](https://github.com/universaladmin-mc/universaladmin-coreprotect) ·
[Bugs and ideas](https://github.com/universaladmin-mc/UniversalAdmin/issues) ·
[Changelog](https://github.com/universaladmin-mc/universaladmin-coreprotect/blob/main/CHANGELOG.md)

---

## UniversalAdmin WorldGuard

| Field | Value |
|---|---|
| Name | UniversalAdmin WorldGuard |
| Slug | `universaladmin-worldguard` |
| Categories | Management, Utility |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · same as UniversalAdmin |
| License | GPL-3.0-or-later |
| Icon | `assets/icon-worldguard.png` |
| Links | Source: `universaladmin-mc/universaladmin-worldguard`; issues: `universaladmin-mc/UniversalAdmin`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/worldguard/ |
| Dependencies | UniversalAdmin and WorldGuard (required) |

### Summary

> UniversalAdmin extension for WorldGuard: regions in the admin menu, flags and members changed with forms, and an answer to "why can't I build here?".

### Description

---

The regions of [WorldGuard](https://modrinth.com/plugin/worldguard) in UniversalAdmin's menu, and an answer to "why can't I build here?".

An official extension for [UniversalAdmin](https://modrinth.com/plugin/universaladmin), the free all-in-one admin plugin for Paper.

## What it does

- **On the profile:** the regions where a player is standing, whether they are owner, member or neither, and whether they may break and place blocks, open chests, use doors and fight there. Every answer names the region and the flag behind it: "Region shop: flag block-place is deny".
- **All regions:** of every world, with search. Size, corners, priority, parent, owners, members and flags, and a teleport to a safe place inside.
- **Changes with forms:** flags, priority, owners and members, each with a permission of its own. The audit log has the value before and after.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1 |
| Java | the one your Paper version needs (21 or newer) |
| UniversalAdmin | 2.3 or newer |
| WorldGuard | 7.0.14 or newer, in the version for your Paper, with the WorldEdit it needs |

Tried on Paper 1.21.11 with WorldGuard 7.0.17 and on 26.4.1 with 7.0.22. Purpur is built on Paper and can run it, too, but is not tested. Spigot, CraftBukkit and Folia are not supported.

## Installation

1. Put the jar next to UniversalAdmin, WorldGuard and WorldEdit into `plugins/`.
2. Restart the server. `/admin modules` lists the extension.

There is nothing to set up.

UniversalAdmin looks for new versions of the extension along with its own.

## Commands

| Command | What it does |
|---|---|
| `/admin region` | Opens the menu; the console gets the number of regions in each world |
| `/admin region here [player]` | Which regions are there, and who may do what and why |
| `/admin region <region> [world]` | Opens the region; the console gets it as text |
| `/admin region tp <region> [world]` | Teleports you into it |

`/rg` stays WorldGuard's own command.

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `universaladmin.worldguard.view` | operators | Seeing regions, who may do what in them, and where any player is or left the server |
| `universaladmin.worldguard.teleport` | operators | Teleporting into a region |
| `universaladmin.worldguard.members` | operators | Adding and removing owners and members |
| `universaladmin.worldguard.flags` | operators | Setting and removing flags |
| `universaladmin.worldguard.priority` | operators | Changing the priority |
| `universaladmin.worldguard.delete` | operators | Deleting regions |

With UniversalAdmin 2.6 or newer the [staff ranks](https://universaladmin-mc.github.io/UniversalAdmin/user/team/#in-the-extensions) bring them along: helpers look, moderators also teleport, admins also change members and priority and delete regions, owners also set flags. On an updated server that starts once `ranks.rights-version` is `"2.6"`. Before that, give them out with your permission plugin.

Every change needs the first one, too. Whoever has `universaladmin.worldguard.flags` may set every flag of every region, whatever WorldGuard's own permissions say. Give it only to people you trust like an operator: other plugins can add flags that run commands from the console.

## Good to know

- The answers are WorldGuard's: the extension asks it the same as when somebody really places a block. Other plugins that forbid something on their own are not seen.
- Deleting a region asks first. There is no undo, but the audit log keeps what the region was.
- Creating and moving regions is left out: that needs a selection, and WorldEdit's wand with `/rg define` is the better tool.
- For players who are offline the place is the one where they left. Whether their groups are known depends on your permission plugin; if not, the page says so.

## Links

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/extensions/worldguard/) ·
[Source code](https://github.com/universaladmin-mc/universaladmin-worldguard) ·
[Bugs and ideas](https://github.com/universaladmin-mc/UniversalAdmin/issues) ·
[Changelog](https://github.com/universaladmin-mc/universaladmin-worldguard/blob/main/CHANGELOG.md)

---

## UniversalAdmin MiniMOTD

| Field | Value |
|---|---|
| Name | UniversalAdmin MiniMOTD |
| Slug | `universaladmin-minimotd` |
| Categories | Management, Utility |
| Environment | Server-side only |
| Loaders / game versions | Paper, Purpur · same as UniversalAdmin |
| License | GPL-3.0-or-later |
| Icon | `assets/icon-minimotd.png` |
| Links | Source: `universaladmin-mc/universaladmin-minimotd`; issues: `universaladmin-mc/UniversalAdmin`; wiki: https://universaladmin-mc.github.io/UniversalAdmin/extensions/minimotd/ |
| Dependencies | UniversalAdmin and MiniMOTD (required) |

### Summary

> UniversalAdmin extension for MiniMOTD: a maintenance text of your own in the server list, with the expected end and an icon, and no vanished players in its count.

### Description

---

With [MiniMOTD](https://modrinth.com/plugin/minimotd) on your server, the server list says when there is maintenance and until when, and does not give vanished staff away.

An official extension for [UniversalAdmin](https://modrinth.com/plugin/universaladmin), the free all-in-one admin plugin for Paper.

## What it does

- **Maintenance:** while this server or the network is in maintenance, the server list shows two lines of your own, with "Maintenance" in place of the player count. The expected end, the time left, the reason and an icon can be part of it. When maintenance ends, MiniMOTD's texts are back at once.
- **Vanish:** vanished players are not counted, and their names are not in the list over the player count. MiniMOTD's fake players and "just x more" start from the corrected number.
- **Menu:** `/admin` → **Server list** shows the entry as players see it now and as it looks during maintenance, and changes the texts.

## Requirements

| | Supported versions |
|---|---|
| Paper | 1.21.7 - 1.21.11, 26.1.1 - 26.4.1 |
| Java | the one your Paper version needs (21 or newer) |
| UniversalAdmin | 2.0 or newer |
| MiniMOTD | tested with 2.2.5; without it the extension does the same for the text from `server.properties` |

Tested on Paper 1.21.7, 1.21.11, 26.3 and 26.4.1, but not behind a proxy. Purpur is built on Paper and can run it, too, but is not tested. Spigot, CraftBukkit and Folia are not supported.

## Installation

1. Put the jar next to UniversalAdmin and MiniMOTD into `plugins/`.
2. Restart the server. `/admin modules` lists the extension.

UniversalAdmin looks for new versions of the extension along with its own.

## Commands

| Command | What it does |
|---|---|
| `/admin minimotd` | Opens the page; on the console the same as `status` |
| `/admin minimotd status` | What is on, and the maintenance text |
| `/admin minimotd maintenance <on\|off>` | The maintenance text in the server list |
| `/admin minimotd end <time\|none>` | When maintenance should be over: `2h30m`, `18:30`, `none` |
| `/admin minimotd reload` | Makes MiniMOTD read its files again |

Maintenance itself is switched with UniversalAdmin's `/admin maintenance`.

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `universaladmin.minimotd.view` | operators | Seeing the page and the status |
| `universaladmin.minimotd.maintenance` | operators | Switching the maintenance text on and off |
| `universaladmin.minimotd.texts` | operators | Changing the maintenance text |
| `universaladmin.minimotd.end` | operators | Setting the expected end |
| `universaladmin.minimotd.reload` | operators | Reloading MiniMOTD |

With UniversalAdmin 2.6 or newer the [staff ranks](https://universaladmin-mc.github.io/UniversalAdmin/user/team/#in-the-extensions) bring them along: admins have all but the last one, owners that one as well. On an updated server that starts once `ranks.rights-version` is `"2.6"`. Before that, give them out with your permission plugin.

How many players are vanished is only shown to those who see them anyway.

## Settings

On the page **Server list**, or under `minimotd:` in UniversalAdmin's `config.yml`. The texts are in [MiniMessage](https://docs.papermc.io/adventure/minimessage/format/) format; `<reason>`, `<end>` and `<remaining>` are filled in.

| Setting | Default | Meaning |
|---|---|---|
| `minimotd.maintenance.show` | `true` | Shows the maintenance text for as long as maintenance is on |
| `minimotd.maintenance.line-1` | `<gold><bold>Maintenance` | First line |
| `minimotd.maintenance.line-2` | `<gray>We will be back soon.` | Second line |
| `minimotd.maintenance.line-2-with-end` | `<gray>Back in about <white><remaining>` | Second line while the expected end is known; empty: always the other one |
| `minimotd.maintenance.instead-of-player-count` | `<red>Maintenance` | In place of the player count; empty: the count stays |

For an icon of its own put a PNG of 64 x 64 pixels at `plugins/UniversalAdminMiniMOTD/maintenance.png`.

## Good to know

- Behind Velocity or BungeeCord players see the entry of the proxy. What this extension does on a Paper server does not reach it; the page says so.
- The expected end is something you say yourself. It does not end the maintenance; UniversalAdmin's schedule can do that.
- With this extension only these settings count: `maintenance.show-in-server-list` of UniversalAdmin 2.5 or newer has no effect.
- Links and hover texts are left out in the server list, and a text that is far too long for two lines is cut.
- The query protocol (`enable-query` in `server.properties`, off by default) still names everybody.
- MiniMOTD's own texts are changed in `plugins/MiniMOTD/main.conf`, not in the menu.

## Links

[Documentation](https://universaladmin-mc.github.io/UniversalAdmin/extensions/minimotd/) ·
[Source code](https://github.com/universaladmin-mc/universaladmin-minimotd) ·
[Bugs and ideas](https://github.com/universaladmin-mc/UniversalAdmin/issues) ·
[Changelog](https://github.com/universaladmin-mc/universaladmin-minimotd/blob/main/CHANGELOG.md)

---
