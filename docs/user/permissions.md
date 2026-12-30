# Permissions

Every action UniversalAdmin can perform has its own node, so you can give a
helper "kick and mute" without "ban", or a builder "world time and weather"
without anything else. Nodes are registered at runtime (including those of
extensions), so LuckPerms and other permission plugins list and
auto-complete them. Without a permission plugin, every node except
`universaladmin.reports.create` is available to operators only, and
`universaladmin.schedule.network` to nobody.

Wildcards work as usual - `universaladmin.*` grants everything,
`universaladmin.moderation.*` all of moderation.

## Role templates

For a helper, moderator, admin or owner you do not have to pick nodes: each
has one permission that brings the usual ones along. In the game, `/admin` →
**Staff & rights** says what each of them may do and puts the command into the
chat (needs `universaladmin.settings.manage`).

```
/lp user Mia permission set uarank.moderator
```

See [Setting up your team](team.md) - also for who can act against whom.

## Every node

| Node | Default | What it allows |
|---|---|---|
| **Core** | | |
| `universaladmin.menu.open` | op | Open the `/admin` main menu, choose your own [alerts](alerts.md) |
| `universaladmin.status` | op | `/admin status`, `/admin modules` |
| `universaladmin.doctor` | op | `/admin doctor` and its report file. Shows error messages and the names of servers and plugins, so give it to people who look after the server |
| `universaladmin.reload` | op | `/admin reload` |
| `universaladmin.update.notify` | op | Be told when a new version is out |
| `universaladmin.update.apply` | op | `/admin update`: see new versions and install them |
| `universaladmin.settings.manage` | op | Settings GUI and `/admin settings` |
| **Players** | | |
| `universaladmin.players.view` | op | Player browser, profiles, `/admin info` |
| `universaladmin.players.ip` | op | See a player's IP address, and that of an imported IP ban without a player |
| `universaladmin.players.teleport` | op | Teleport to/with players |
| `universaladmin.players.heal` / `.feed` / `.extinguish` | op | Heal, feed, extinguish |
| `universaladmin.players.effects.add` / `.remove` / `.clear` | op | Potion effects |
| `universaladmin.players.set.health` / `.food` / `.xp` / `.level` | op | Set values |
| `universaladmin.players.fly.toggle` / `.fly.speed` / `.walk-speed` | op | Flight and speed |
| `universaladmin.players.glow` / `.gravity` / `.collision` | op | Toggles |
| `universaladmin.players.gamemode` | op | Gamemode |
| `universaladmin.players.inventory.view` / `.inventory.edit` | op | Inventory editor (edit includes clearing) |
| `universaladmin.players.enderchest.view` / `.enderchest.edit` | op | Ender chest editor |
| **Ranks** (see [Setting up your team](team.md)) | | |
| `uarank.helper` / `.moderator` / `.admin` / `.owner` | nobody | The rank, with its usual permissions. Not part of `universaladmin.*` |
| `universaladmin.ranks.view` | op | See who has which rank (`/admin ranks`, menu) |
| `universaladmin.ranks.forget` | op | Remove somebody from the list who lost their rank while offline |
| **Moderation** | | |
| `universaladmin.moderation.use` | op | Moderation GUI, punishment wizard |
| `universaladmin.moderation.view` | op | Punishment history, `/check`, `/admin punishment <number>` |
| `universaladmin.moderation.kick` | op | Kick |
| `universaladmin.moderation.ban` / `.tempban` / `.ipban` | op | Bans |
| `universaladmin.moderation.mute` / `.tempmute` | op | Mutes |
| `universaladmin.moderation.warn` / `.removewarn` | op | Warnings |
| `universaladmin.moderation.punish` | op | Punishment templates (`/punish`); each step also needs its own punishment's node |
| `universaladmin.moderation.alts` / `.alts.forget` | op | Second accounts and the hint on join / delete a player's stored addresses |
| `universaladmin.bypass.alt-check` | op | Join although an account sharing the address is banned (with `moderation.alts.refuse-banned-alts`) |
| `universaladmin.moderation.unban` / `.unmute` | op | Lift bans/mutes |
| `universaladmin.moderation.freeze` / `.unfreeze` | op | Freeze |
| `universaladmin.moderation.notes` | op | Staff notes on players and on punishments; "player with notes joined" alert |
| `universaladmin.moderation.import` | op | `/admin import` - import punishments from other plugins |
| `universaladmin.moderation.notify` | op | Be told when staff punish or pardon someone |
| `universaladmin.moderation.vanish` | op | Vanish yourself |
| `universaladmin.bypass.vanish` | op | See vanished players - also in network lists, `/admin find` and counts |
| `universaladmin.moderation.godmode` | op | Godmode for yourself |
| `universaladmin.moderation.collision` | op | No-collision for yourself |
| `universaladmin.moderation.staffmode` | op | Staff mode |
| `universaladmin.moderation.staffmode.recover` | op | `/admin staff recover` |
| **Reports** | | |
| `universaladmin.reports.create` | **everyone** | `/report` |
| `universaladmin.reports.view` | op | See reports, get notified about new ones |
| `universaladmin.reports.manage` | op | Take, give away, comment, resolve and reject reports, teleport to them |
| `universaladmin.reports.bypass-limits` | op | No report cooldown or open-report limit |
| **Chat** | | |
| `universaladmin.chat.staff` | op | Read and write staff chat |
| `universaladmin.chat.manage` | op | Lock, slow mode, clear chat |
| `universaladmin.chat.bypass` | op | Chat while locked/slowed; history survives a clear |
| `universaladmin.chat.protection.notify` | op | Be told when a rule found something |
| `universaladmin.chat.protection.violations` | op | See who broke a rule, with the text (`/admin` → Chat, and on the profile) |
| `universaladmin.chat.protection.view` | op | Look at the rules and the blocked words, `/admin filter status`, `list` and `test` |
| `universaladmin.chat.protection.manage` | op | Change the chat protection and the blocked words; comes with the two above. With `apply-bukkit-child-permissions: false` in LuckPerms, or if you set this one to `false`, give the two above themselves |
| `universaladmin.chat.protection.bypass` | op | Write without being checked by the chat protection |
| `universaladmin.chat.protection.bypass.<rule>` | op | The same for one rule: `advertising`, `words`, `flood`, `repeat`, `stretched-letters`, `caps` |
| **Nick** | | |
| `universaladmin.nick.use` | op | Nick yourself |
| `universaladmin.nick.others` | op | End other players' nicks |
| `universaladmin.nick.see` | op | See the real name behind a nick (player list, profile, `/nick list`, answers and announcements) and find the player by it |
| **Inventory backups** | | |
| `universaladmin.backups.view` | op | See inventory backups and what is in them |
| `universaladmin.backups.create` | op | Take a backup by hand |
| `universaladmin.backups.restore` | op | Restore a backup or a part of it, cancel a waiting restore, hear when one did not work out |
| `universaladmin.backups.take` | op | Give a player single items out of a backup |
| `universaladmin.backups.teleport` | op | Teleport to where a backup was taken |
| **Schedule** | | |
| `universaladmin.schedule.view` | op | See the scheduled tasks |
| `universaladmin.schedule.manage` | op | Manage tasks - creating, changing, switching on, postponing and running one also needs the permission of what it does; the messages about a coming restart and about a task that failed |
| `universaladmin.schedule.commands` | op | Tasks that run console commands (also needs `schedule.console-commands`) |
| `universaladmin.schedule.network` | nobody | In a network, on top of the ones above: tasks that run on another server or on every server |
| **Server** | | |
| `universaladmin.server.view` | op | Server dashboard, `/admin server status` |
| `universaladmin.server.broadcast` | op | Broadcasts, titles, action bars |
| `universaladmin.server.maintenance` | op | Maintenance mode and its allow-list |
| `universaladmin.server.maintenance.network` | op | The whole network's maintenance and its allow-list (network mode; also needs `server.maintenance`) |
| `universaladmin.server.shutdown` / `.restart` | op | Shutdown/restart with countdown |
| `universaladmin.bypass.maintenance` | op | Join during maintenance - this server's and the network's |
| **Worlds** | | |
| `universaladmin.worlds.view` / `.view.seed` | op | World browser; the seed separately |
| `universaladmin.worlds.teleport` | op | Teleport to a world's spawn |
| `universaladmin.worlds.spawn.set` / `.time.set` / `.weather.set` / `.difficulty.set` | op | World settings |
| `universaladmin.worlds.border.manage` / `.gamerule.manage` | op | Border, gamerules |
| **Whitelist** | | |
| `universaladmin.whitelist.view` / `.toggle` / `.add` / `.remove` | op | Whitelist |
| `universaladmin.whitelist.temporary` | op | Whitelist with an expiry date |
| `universaladmin.whitelist.network` | op | Manage the network whitelist (with `.toggle`/`.add`/`.remove`) |
| `universaladmin.bypass.network-whitelist` | op | Join while the network whitelist is on without being on it |
| **Performance** | | |
| `universaladmin.performance.view` | op | Dashboard, `/admin perf`; receives performance alerts |
| `universaladmin.performance.teleport` | op | Teleport to the places with the most entities |
| `universaladmin.performance.entity-clear` | op | Entity clear |
| **Audit log** | | |
| `universaladmin.audit.view` | op | Audit log list, `/admin audit` |
| `universaladmin.audit.details` | op | Full detail of an entry (old/new values, metadata) |
| **Network** (only with [network mode](network.md)) | | |
| `universaladmin.network.view` | op | Network menu, `/admin network`, `/admin find` |
| `universaladmin.network.goto` | op | Go to another server or to a player there (`/admin tp`, `/admin connect`) |
| `universaladmin.network.send` | op | Move other players between servers (`/admin tphere`, `/admin send`) |
| `universaladmin.network.alert` | op | `/admin alert` on every server |
| **Extensions** | | See the page of each one: [CoreProtect](../extensions/coreprotect.md#permissions), [Discord](../extensions/discord.md#commands), [MiniMOTD](../extensions/minimotd.md#permissions), [Vault](../extensions/vault.md#permissions), [Voice Chat](../extensions/voicechat.md#permissions), [WorldGuard](../extensions/worldguard.md#permissions) - and [which staff rank has what](team.md#in-the-extensions) |
| **Proxy plugins** (on the proxy) | | |
| `universaladmin.velocity.status` | - | `/uavelocity` (Velocity) |
| `universaladmin.bungee.status` | - | `/uabungee` (BungeeCord) |

Everybody can switch off for themselves what a permission tells them - see
[Alerts for staff](alerts.md).

## How checks work

GUI buttons and commands only *hide* what you may not use; the real check
happens when the action runs (`ActionExecutor`), so a permission can never
be bypassed by a stale GUI or a typed command. Every check goes through
Bukkit's normal permission system, so any permission plugin works.

## For developers

A module or extension registers its nodes through
`ModuleContext#registerPermission` - never in `plugin.yml`. See
[docs/extensions/getting-started.md](../extensions/getting-started.md).
