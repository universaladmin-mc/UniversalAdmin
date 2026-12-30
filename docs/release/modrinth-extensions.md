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

UniversalAdmin's staff ranks can all see the balance. Of the ranks only the owner can change it, with UniversalAdmin 2.6 or newer; before that no rank can.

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
