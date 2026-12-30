# Commands

Everything lives under **`/admin`** (aliases `/ua`, `/uadmin`). `/admin` on
its own opens the main menu; `/admin help` lists every command *you* may use,
clickable, and every command has tab completion.

Most commands also have a **shortcut**: `/kick Steve` is the same as
`/admin kick Steve`. Shortcuts can be switched off as a whole
(`commands.shortcuts.enabled: false`) or one by one
(`commands.shortcuts.disabled: [ban, mute]`) if another plugin should keep a
label - `/universaladmin:<label>` always works, whatever other plugins do.
`/report` and `/staffchat` are always registered.

**Arguments:** `<required>`, `[optional]`. A *player* can be anyone who has
been on the server before (online or offline) unless the command says
*online*. A *duration* looks like `30m`, `2h`, `7d`, `2w` or `1d12h`;
`permanent` means no expiry.

Every command runs the same audited action as the matching GUI button - the
permission listed is checked by the action itself, not just by the command.

## Core

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin` · `/admin menu` | - | `universaladmin.menu.open` | Main menu (console: status report) |
| `/admin help [page]` | - | - | Commands you may use |
| `/admin status` | - | `universaladmin.status` | Version, uptime, modules, database |
| `/admin modules` | - | `universaladmin.status` | Every module and extension with its state |
| `/admin doctor` | - | `universaladmin.doctor` | What is wrong with the server and what to do about it - a menu page, as text in the console (see [doctor.md](doctor.md)) |
| `/admin doctor report` | - | `universaladmin.doctor` | Writes `doctor-report.txt` into the plugin folder, for an issue on GitHub. Nothing is uploaded |
| `/admin reload` | - | `universaladmin.reload` | Reloads `config.yml` and the language files (never Bukkit's `/reload`) |
| `/admin alerts` | - | `universaladmin.menu.open` | A switch for each [alert](alerts.md) you get as staff - only for you |
| `/admin alerts list` | - | `universaladmin.menu.open` | The same in the chat |
| `/admin alerts <alert> [on\|off]` | - | `universaladmin.menu.open` | Switches one, e.g. `/admin alerts reports off` |
| `/admin ranks` | - | `universaladmin.ranks.view` | Who has which [staff rank](team.md), since when, and how to give one |
| `/admin ranks forget <player>` | - | `universaladmin.ranks.forget` | Remove somebody from that list who lost their rank while offline, or what other servers of the network still have written down about it |
| `/admin update` | - | `universaladmin.update.apply` | Shows the installed and the newest version of UniversalAdmin and its extensions, with what is new. Installs nothing (see [Updating](installation.md#updating)) |
| `/admin update confirm [plugin]` | - | `universaladmin.update.apply` | Downloads what the list showed, or only one plugin from it; applied on the next restart |
| `/admin settings [list [section] \| get <path> \| set <path> <value> \| reset <path>]` | - | `universaladmin.settings.manage` | Settings GUI, or read/change settings from chat |

## Moderation

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin kick <player> [reason]` | `/kick` | `moderation.kick` | Kick (player must be online) |
| `/admin ban <player> [duration] [reason]` | `/ban` | `moderation.ban` (`moderation.tempban` with a duration) | Ban - `/ban Steve 7d griefing` is a temp-ban |
| `/admin tempban <player> <duration> [reason]` | `/tempban` | `moderation.tempban` | Temporary ban |
| `/admin ipban <player> [duration] [reason]` | `/ipban` | `moderation.ipban` | Ban the IP the player last joined from |
| `/admin mute <player> [duration] [reason]` | `/mute` | `moderation.mute` (`moderation.tempmute` with a duration) | Mute |
| `/admin tempmute <player> <duration> [reason]` | `/tempmute` | `moderation.tempmute` | Temporary mute |
| `/admin chatmute <player> [duration] [reason]` | `/chatmute` | `moderation.tempmute`; `moderation.mute` without a duration | Mute in the chat only - the voice chat stays free |
| `/admin voicemute <player> [duration] [reason]` | `/voicemute` | `moderation.tempmute`; `moderation.mute` without a duration | Mute in the voice chat only - needs [UniversalAdmin Voice Chat](../extensions/voicechat.md) |
| `/admin warn <player> [reason]` | `/warn` | `moderation.warn` | Warning (shown to the player, at the next join if they are offline; kept in history) |
| `/admin punish <player> [template] [note]` | `/punish` | `moderation.use`; applying a template `moderation.punish` + the step's own node | The next step of a punishment template - see [moderation.md](modules/moderation.md#punishment-templates). Without a template: the punishment wizard (console and Discord: what each template would do) |
| `/admin unban <player>` | `/unban` | `moderation.unban` | Lift a ban |
| `/admin unmute <player>` | `/unmute` | `moderation.unmute` | Lift a mute |
| `/admin unwarn <id>` | `/unwarn` | `moderation.removewarn` | Remove a warning (its number, from `/history`) |
| `/admin freeze <player> [reason]` | `/freeze` | `moderation.freeze` | Freeze in place |
| `/admin unfreeze <player>` | `/unfreeze` | `moderation.unfreeze` | Unfreeze |
| `/admin history <player> [page]` | `/history` | `moderation.view` | Full punishment history with numbers; for a warning also whether the player has seen it |
| `/admin punishment <number>` | - | `moderation.view` | Everything about one punishment, with buttons - see [moderation.md](modules/moderation.md#punishment-numbers) |
| `/admin punishment <number> note <text>` | - | `moderation.view` + `moderation.notes` | Write a note or a link on it |
| `/admin punishment <number> lift` | - | `moderation.view` + the node for lifting it (`moderation.unban`, ...) | Lift this ban, mute, freeze or warning; others of the player stay |
| `/admin punishment <number> profile` | - | `moderation.view` + `players.view` | Open the player's profile |
| `/admin alts <player> [forget]` | - | `moderation.alts` (`forget`: `moderation.alts.forget`) | Second accounts - from the same address (opt-in, see [moderation.md](modules/moderation.md#alt-detection)) |
| `/admin check <player>` | `/checkban` | `moderation.view` | Banned / muted / frozen right now? |
| `/admin moderate <player> [mute]` | - | `moderation.use` | Opens the punishment wizard GUI (also `/punish <player>`); with `mute` straight the mute form |
| `/admin notes <player> [add <text>]` · `/admin notes remove <id>` | - | `moderation.notes` | Staff notes about a player |
| `/admin vanish` | `/vanish`, `/v` | `moderation.vanish` | Toggle your vanish |
| `/admin godmode` | `/god` | `moderation.godmode` | Toggle your godmode |
| `/admin nocollision` | `/nocollision` | `moderation.collision` | Toggle your collision |
| `/admin staff` | `/staff` | `moderation.staffmode` | Enter/leave staff mode |
| `/admin staff recover [player]` | - | `moderation.staffmode.recover` | Restore a stuck staff-mode inventory |
| `/admin import [source] [confirm]` | - | `moderation.import` | Import punishments from LiteBans, AdvancedBan, the vanilla ban lists or EssentialsX - without `confirm` only a preview ([import.md](import.md)) |

(Permission names in these tables omit the leading `universaladmin.`.)

## Players

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin player <player>` | - | `players.view` | Opens the player's profile |
| `/admin info <player>` | `/seen`, `/whois` | `players.view` | First join, last seen, playtime, location, state |
| `/admin heal [player]` | `/heal` | `players.heal` | Full health |
| `/admin feed [player]` | `/feed` | `players.feed` | Full hunger and saturation |
| `/admin extinguish [player]` | `/extinguish` | `players.extinguish` | Stop burning |
| `/admin fly [player]` | `/fly` | `players.fly.toggle` | Toggle flight |
| `/admin gamemode <mode> [player]` | `/gm` | `players.gamemode` | `survival`/`creative`/`adventure`/`spectator`, `s`/`c`/`a`/`sp`, `0`-`3` |
| `/admin speed <fly\|walk> <0-10> [player]` | `/speed` | `players.fly.speed` / `players.walk-speed` | 1 = default fly, 2 = default walk speed |
| `/admin tp <player> [destination]` | `/tpto` | `players.teleport` | To a player, or one player to another. Network mode: a player on another server - you are sent there, next to them (`network.goto`) |
| `/admin tphere <player>` | `/tphere` | `players.teleport` | Bring a player to you. Network mode: also from another server (`network.send`) |
| `/admin invsee <player>` | `/invsee` | `players.inventory.view` (`.edit` to change) | Live inventory editor |
| `/admin endersee <player>` | `/endersee` | `players.enderchest.view` (`.edit` to change) | Live ender chest editor |
| `/admin clearinv <player> confirm` | `/clearinv` | `players.inventory.edit` | Empty a player's inventory |

`[player]` defaults to yourself. In network mode every command that takes a
player name finds players of the whole network - also ones who only ever
played on another server.

## Reports

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/report <player> <reason>` | always on | `reports.create` (everyone) | Report a player to the staff team |
| `/admin reports` | - | `reports.view` | Reports GUI (console: open reports) |
| `/admin reports open\|all` | - | `reports.view` | List reports in chat |
| `/admin reports view <id>` | - | `reports.view` | Report details (GUI for players) |
| `/admin reports claim\|resolve\|reject <id> [note]` | - | `reports.manage` | Handle a report |
| `/admin reports release <id>` | - | `reports.manage` | Put a report back that you have taken |
| `/admin reports assign <id> <player>` | - | `reports.manage` | Give a report to somebody on the team |
| `/admin reports comment <id> <text>` | - | `reports.manage` | Write something down for whoever goes on with it |

## Chat

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/staffchat [message]` | `/sc`, always on | `chat.staff` | Message the staff chat; without a message: toggle staff chat mode |
| `/admin chat lock\|unlock` | - | `chat.manage` | Only staff (`chat.bypass`) can talk while locked |
| `/admin chat slow <duration\|off>` | - | `chat.manage` | One message per player per interval |
| `/admin chat clear` | - | `chat.manage` | Clear the chat for everyone without `chat.bypass` |
| `/admin chat status` | - | `chat.manage` | Lock and slow-mode state |
| `/admin filter on\|off` | - | `chat.protection.manage` | Switch the [chat protection](modules/chat.md#chat-protection) on or off |
| `/admin filter [status]` | - | `chat.protection.view` | The rules of the [chat protection](modules/chat.md#chat-protection) |
| `/admin filter test <text>` | - | `chat.protection.view` | Which rules would react to a text, and why |
| `/admin filter add\|remove <word>` | - | `chat.protection.manage` | Change the list of blocked words |
| `/admin filter list` | - | `chat.protection.view` | Show the list of blocked words |

Staff can also start a chat message with `#` to send it to staff chat
(`chat.staff-chat.prefix`).

## Nick

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin nick <name> [account\|own\|random]` | `/nick` | `nick.use` | Play under another name - with the skin of that account, another account's, your own or a random one |
| `/admin nick random` | `/nick` | `nick.use` | A random name and skin |
| `/admin nick off [player]` | `/nick` | `nick.use`; `nick.others` for another player | Be yourself again |
| `/admin unnick [player]` | `/unnick` | `nick.use`; `nick.others` for another player | The same |
| `/admin nick list` | `/nick` | `nick.see` | Every nick shown right now, with the real name |

Details: [Nick](modules/nick.md).

## Inventory backups

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin backups [player]` | `/invbackups` | `backups.view` | The backups of a player, or the newest of everybody (console: a list) |
| `/admin backup <player>` | - | `backups.create` | Back up what a player carries right now |
| `/admin restore <player> [id\|last\|death] [all\|inventory\|enderchest\|xp]` | - | `backups.restore` | Give a backup back - at once, or when they join; without an id: show which there are (needs `backups.view`) |

A backup that was restored before needs `confirm` at the end. Details:
[Inventory backups](modules/backups.md).

## Schedule

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin schedule [list]` | - | `schedule.view` | The scheduled tasks and their next runs (menu for players) |
| `/admin schedule info <task>` | - | `schedule.view` | What it does, when, and how the last run went |
| `/admin schedule run <task>` | - | `schedule.manage` + the permission of what it does | Run it now |
| `/admin schedule enable\|disable <task>` | - | `schedule.manage`; `enable` also the permission of what it does | Switch a task on or off |
| `/admin schedule skip <task>` | - | `schedule.manage` | Leave out the next run, or stop its countdown |
| `/admin schedule postpone <task> <time>` | - | `schedule.manage` + the permission of what it does | Move the next run, e.g. `30m` |
| `/admin schedule delete <task> confirm` | - | `schedule.manage` | Delete a task |

In a network, tasks that also run elsewhere take `schedule.network` for all
of it except looking. Tasks are created in the menu. Details: [Schedule](modules/schedule.md).

## Server

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin broadcast <message>` | `/broadcast`, `/bc` | `server.broadcast` | Message to everyone (MiniMessage allowed) |
| `/admin server [status]` | - | `server.view` | Version, uptime, players, memory, CPU |
| `/admin server title <title> [\| subtitle]` | - | `server.broadcast` | Title for everyone |
| `/admin server actionbar <text>` | - | `server.broadcast` | Action bar for everyone |
| `/admin server shutdown\|restart [now\|5m] [reason]` | - | `server.shutdown` / `server.restart` | At once, in five minutes, or after the configured countdown (`server.countdown.*`) |
| `/admin server cancel` | - | `server.shutdown` / `server.restart` | Cancel a pending shutdown/restart |
| `/admin maintenance on [kick] [reason]` | `/maintenance` | `server.maintenance` | Maintenance mode - `kick` also kicks everyone without bypass |
| `/admin maintenance off\|status\|list` | `/maintenance` | `server.maintenance` | `status` also shows the network's |
| `/admin maintenance allow\|deny <player>` | `/maintenance` | `server.maintenance` | Maintenance allow-list - by name or [nick](modules/nick.md) |
| `/admin maintenance network on\|off\|status\|list\|allow\|deny ...` | `/maintenance` | `server.maintenance` + `server.maintenance.network` | The whole network's maintenance (network mode) - see [network.md](network.md#maintenance) |

## Worlds

| Command | Permission | What it does |
|---|---|---|
| `/admin worlds` | `worlds.view` | Every loaded world |
| `/admin world [world] info` | `worlds.view` | World details |
| `/admin world [world] tp` | `worlds.teleport` | Teleport to the world's spawn |
| `/admin world [world] time <day\|noon\|night\|midnight\|ticks>` | `worlds.time.set` | |
| `/admin world [world] weather <clear\|rain\|thunder>` | `worlds.weather.set` | |
| `/admin world [world] difficulty <peaceful\|easy\|normal\|hard>` | `worlds.difficulty.set` | |
| `/admin world [world] setspawn` | `worlds.spawn.set` | Spawn at your position |
| `/admin world [world] border <size> [seconds]` · `border center <x> <z>\|here` | `worlds.border.manage` | |
| `/admin world [world] gamerule <rule> <value>` | `worlds.gamerule.manage` | |

Leave out `[world]` to use the world you are in.

## Whitelist

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin whitelist on\|off` | `/wl` | `whitelist.toggle` | |
| `/admin whitelist add <player> [duration] [reason]` | `/wl` | `whitelist.add` (`whitelist.temporary` with a duration) | Works for players who never joined |
| `/admin whitelist remove <player>` | `/wl` | `whitelist.remove` | |
| `/admin whitelist list` | `/wl` | `whitelist.view` | |
| `/admin whitelist network on\|off\|status\|add\|remove\|list ...` | `/wl` | as above + `whitelist.network` | The network whitelist (network mode) - see [whitelist.md](modules/whitelist.md#network-whitelist) |

## Performance

| Command | Shortcut | Permission | What it does |
|---|---|---|---|
| `/admin perf` | `/lag` | `performance.view` | TPS, MSPT, memory, chunks, entities |
| `/admin entities` | - | `performance.view` | Most common entity types, per-world counts |
| `/admin entities clear <type\|items\|monsters\|animals\|minecarts\|all> [world] confirm` | - | `performance.entity-clear` | Safe entity clear - players and protected types are never removed |

## Audit log

| Command | Permission | What it does |
|---|---|---|
| `/admin audit [player] [page]` | `audit.view` | Newest entries, optionally only one player's |

## Network

Only in network mode - see [network.md](network.md).

| Command | Permission | What it does |
|---|---|---|
| `/admin network [server]` (`/admin net`) | `network.view` | All servers with players and TPS, or the players on one |
| `/admin find <player>` | `network.view` | Which server a player is on |
| `/admin send <player> <server>` | `network.send` | Move a player to another server |
| `/admin connect <server>` | `network.goto` | Go to another server |
| `/admin alert <message>` | `network.alert` | Broadcast on every server (MiniMessage) |

## Extensions

Extensions add their own commands under `/admin` - they appear in
`/admin help` automatically. The official Discord extension adds
`/admin discord <status|test|reload>` (`universaladmin.discord.manage`).
