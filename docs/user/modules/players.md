# Players

The Players module is a player browser, profile viewer, and admin-action
toolkit built entirely on the existing Module/GUI/Action/Audit/Settings
infrastructure - no shortcuts specific to a built-in module (see docs/development/architecture-rules.md's
"Built-in Modules Stay Extension-Friendly"). Every mutation is an
`Action` run through `ActionExecutor`, so it is permission-checked and
audited the same way regardless of whether it's clicked in the GUI or (in
the future) invoked from a command.

Open via `/admin` → **Players** (needs `universaladmin.players.view`).

## Player Browser

**Find a player...** in the main menu asks for a name or a part of it: one hit
opens the profile, several are a list. It finds everybody who was ever on the
server - in a network, on any server of it. Somebody in vanish whom you may
not see is listed like a player who is offline.

The **Players** button of the main menu opens the online players. The
three lists are tabs in the header - **Online**, **Offline** and
**Recently seen**; the open one is white:

- **Online Players** - currently connected players, with cycling **World**
  and **Gamemode** filter buttons (only meaningful for online players - an
  offline player's world/gamemode isn't available without loading their
  data, see "Offline limitations" below) and a name sort. In
  [network mode](../network.md) the list holds **every player of the
  network** with the server they are on, plus a **Server** filter and
  sorting by name or by server. Players on another server open the same
  profile: it says where they are and offers **Teleport to player**,
  **Bring to me** and **Send to server...**; what needs them on this server
  (live inventory, ender chest, effects) is grey. Vanished players stay
  hidden from staff without `universaladmin.bypass.vanish`; players on
  servers without UniversalAdmin have no profile and are only in the
  Network menu.
- **Offline Players** - every player who has ever joined and is not online,
  backed by a small indexed table (`player_profiles`) rather than Bukkit's
  own (documented slow) `getOfflinePlayers()` scan. Has a name-search box,
  which finds players who are online as well, and a sort toggle (name / last
  seen).
- **Recently Seen** - the same offline list, fixed to last-seen-first.

Every list is capped at `players.gui.max-results` (default 200, see
"Settings" below) profiles per query - a deliberate bound, not a bug: the
underlying query is `ORDER BY ... LIMIT ?` at the database layer, so raising
the cap doesn't change what's *findable* (search still works), just how many
rows one unfiltered browse shows at once.

## Player Profile

Clicking a player opens their profile - the place for everything about
them. Every button has its own place: what cannot work right now is grey and
says why, what you may not do is not there.

**On the left**, what is known about them, with the important part in the name:

- **Who** - name and state: `Alina_B - muted, 2d 6h left`, `Alina_B - clean`.
  The head glints while a mute, ban or freeze is in force; below the name is
  what for and by whom (needs `universaladmin.moderation.view`).
- **Where** - world or server, coordinates, respawn location.
- **Playtime** - on this server; below it first and last seen and how long they
  have been online. The first time is the earliest one known, in a network
  the one on any server.
- **Health** - below it gamemode, food, level, ping, language and effects.

**On the right**, one row per purpose:

| Row | Buttons |
|---|---|
| **On record** (blue) | punishment history, staff notes, second accounts, reports, chat violations - each with its number, e.g. `Reports (1 open)` -, what staff did (the audit log about this player), the nick |
| **Go and look** (cyan) | watch unseen (switches vanish on, then teleports you there), teleport to them, inventory, ender chest, effects, bring them, send them to another server |
| **Punish** (red) | template, warn, mute, kick, ban, freeze - and everything about punishing, with lifting |
| **Help** (green) | heal, feed, flight, all actions, [inventory backups](backups.md); then the buttons of extensions. More than two of them are behind **More** |

The numbers come a moment after the page. A punishment started here asks the
same questions as on the punish page and comes back to the profile.

**At the bottom**, the previous and next online player (by name) open
their profile in place of this one - "back" still leads to the list -, the
UUID can be copied into the chat, and **Show the IP address** does just that
(needs `universaladmin.players.ip`).

Viewing a profile is not audited, seeing somebody's IP address is - that is why
it takes a click of its own. So is everything below the profile that changes
something.

## Actions

All gated on their own permission node (see "Permissions"), all routed
through `ActionExecutor`, all fail cleanly with a "player is no longer
online" message if the target disconnected between the GUI rendering and
the click landing (a real race, not a hypothetical one).

| Action | Node |
|---|---|
| Teleport Admin → Player, Bring Player → Admin, Player → another Player, Teleport to World Spawn, Teleport to Bed/Respawn, Teleport to Coordinates | `players.teleport` |
| Heal | `players.heal` |
| Feed | `players.feed` |
| Extinguish | `players.extinguish` |
| Clear all effects | `players.effects.clear` |
| Add an effect | `players.effects.add` |
| Remove an effect | `players.effects.remove` |
| Set Health | `players.set.health` |
| Set Food | `players.set.food` |
| Set XP (progress) | `players.set.xp` |
| Set Level | `players.set.level` |
| Toggle Fly (switched off in the air, they land without damage) | `players.fly.toggle` |
| Set Fly Speed | `players.fly.speed` |
| Set Walk Speed | `players.walk-speed` |
| Toggle Glow | `players.glow` |
| Toggle Gravity | `players.gravity` |
| Toggle Collision | `players.collision` |
| Gamemode (Survival/Creative/Adventure/Spectator) | `players.gamemode` |

Health, food, XP and the two speeds are set with a slider that starts at the
player's current value; the level stays a number field, and **Teleport to
Coordinates** is a form with X, Y, Z and the world as a list.

All six teleport variants share one action/permission (`players.teleport`)
- they're the same risk tier and the same GUI section; the audit summary
still distinguishes which variant ran. Every other action above got its own
node deliberately, so e.g. a moderator role can be granted Heal/Feed without
also getting arbitrary Set Health/Set Food access.

A teleported player gets off what they ride, and whoever rides them gets
off too - Paper refuses the teleport otherwise. Healing, feeding, setting
the health, giving an effect and teleporting wait until a dead player has
respawned.

Every action here is online-only. There is no "Kill" action - use Set
Health to a low value if that's the intent.

## Inventory & Ender Chest

Reachable from the profile page **only when the target is online** (grey
otherwise) - editing an offline player's inventory would need
NMS-level player-data-file access, which this project doesn't use (see
docs/development/architecture-rules.md's "Security" section on packet/NMS hacks).

- **Inventory** (`PlayerInventoryPage`) - laid out like the player's own
  screen: main storage in the top three rows, the hotbar below it, then
  helmet, chestplate, leggings, boots and offhand in the bottom row. The book
  in the bottom row explains the layout.
- **Ender Chest** (`PlayerEnderChestPage`) - the 27 ender chest slots; the
  rest of the grid is locked.

Both are **live in both directions**: whatever the player does (picking up,
dropping, eating, moving items) shows up in the editor within one tick, and
with `...inventory.edit`/`...enderchest.edit` every change made in the
editor lands in the player's inventory within one tick - no Save button. A
viewer with only `...view` sees the same live view but cannot move
anything. The same goes for a player whom an extension's rule protects from
that viewer ([who may punish whom](moderation.md#who-may-punish-whom)); the
explanation in the bottom row then says why. If the player logs off, the
editor closes with a notice. The
Staff Mode Inventory/Ender Chest Inspector tools (see
[staff-tools.md](staff-tools.md#tools)) open exactly these pages.

**How the live sync works.** The editor is a normal UniversalAdmin
`GuiView` (so `GuiListener` still owns every click, including the
read-only mode), and `LiveInventoryService` merges it with the real
inventory once per tick, slot by slot: whichever side changed since the
previous tick is copied to the other. If both changed the same slot in the
same tick, the player's inventory wins - copying the editor's stale copy
back could otherwise bring back an item the player had just used or
dropped. The staff member's change is then undone completely: an item they
had taken out is collected from their cursor or inventory again, one they
had put in goes back to them (or to their feet, if their inventory is full).
The same goes for two staff members changing the same slot at once, and for
staff editing their own inventory - no item is doubled or lost. While the
player is on the death screen nothing can be put into their inventory, it
would be gone after the respawn. When either of the two leaves the server,
the last change is still carried over first. Every slot that is not part of
the inventory is locked, so an item can never end up stranded in the menu.

**Audit.** One entry per editing session, not one per click: when the
editor closes, `players.inventory.edit` / `players.enderchest.edit` runs
through `ActionExecutor` (permission check, audit, action event) and the
staff member gets a summary ("Inventory of Steve edited. Slots changed:
3"). The entry records how many slots changed and a coarse
before/after occupancy ("12/41 slots occupied"), **never** the items
themselves - see `InventoryChangeSummary`; item contents are exactly the
kind of sensitive detail the audit log keeps out. Opening an editor
without changing anything records nothing.

**Clear Inventory** is a dangerous action (clears main storage, armor,
offhand, the item on the cursor and the 2x2 crafting grid - matching vanilla
`/clear`, never the ender chest) behind a
confirmation dialog (skipped if `gui.confirmations` is off), gated on
`...inventory.edit`.

## Offline limitations

An offline player has no live entity state. What's still available without
touching NMS or a Mojang API call:

- Name, UUID, First Join, Last Seen, Total Playtime (from Bukkit's own
  `OfflinePlayer` stats/usercache - read off the main thread since it's
  file-backed, see `PlayerService#snapshot`)
- Respawn/bed location (`OfflinePlayer#getBedSpawnLocation()`)

A player this server has never seen, but the database knows - from another
server of the network, or from imported punishments - has a profile as well,
with name, first join and last seen from the database.

A player you may not know to be online looks the same: a
[vanished](staff-tools.md#vanish) one, or one with a [nick](nick.md) whom you look
up by the real name without `universaladmin.nick.see`. Last Seen and Total
Playtime are then those from before they joined, on every server of a network;
whoever was away for less than a minute never left in this sense. By the nick the
page has no UUID, First Join, Total Playtime and respawn location, because the page
of the account has the same.

Not available offline: World, Coordinates, Gamemode, Health, Food,
Saturation, XP, Level, Ping, Locale, Active effects, IP address, Inventory,
Ender Chest. The profile page leaves these fields out for an offline player
rather than showing them blank, and greys out the buttons that need them.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.players.view` | op | Open the player browser and profile pages |
| `universaladmin.players.ip` | op | View a player's IP address |
| `universaladmin.players.teleport` | op | All teleport variants |
| `universaladmin.players.heal` | op | Heal |
| `universaladmin.players.feed` | op | Feed |
| `universaladmin.players.extinguish` | op | Extinguish |
| `universaladmin.players.effects.clear` | op | Clear potion effects |
| `universaladmin.players.effects.add` | op | Add a potion effect |
| `universaladmin.players.effects.remove` | op | Remove one potion effect |
| `universaladmin.players.set.health` | op | Set health |
| `universaladmin.players.set.food` | op | Set food level |
| `universaladmin.players.set.xp` | op | Set XP progress |
| `universaladmin.players.set.level` | op | Set level |
| `universaladmin.players.fly.toggle` | op | Toggle fly |
| `universaladmin.players.fly.speed` | op | Set fly speed |
| `universaladmin.players.walk-speed` | op | Set walk speed |
| `universaladmin.players.glow` | op | Toggle glowing |
| `universaladmin.players.gravity` | op | Toggle gravity |
| `universaladmin.players.collision` | op | Toggle collision |
| `universaladmin.players.gamemode` | op | Change gamemode |
| `universaladmin.players.inventory.view` | op | View main inventory, armor, offhand |
| `universaladmin.players.inventory.edit` | op | Edit/clear main inventory, armor, offhand |
| `universaladmin.players.enderchest.view` | op | View ender chest |
| `universaladmin.players.enderchest.edit` | op | Edit ender chest |

See [docs/user/permissions.md](../permissions.md) for how these fit into
the platform-wide list, and [docs/architecture/actions.md](../../architecture/actions.md)
for how a node on `ActionDefinition.Builder#permission(...)` gets enforced.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `players.gui.max-results` | 200 | Upper bound on one Offline Players/Search/Recently Seen query |

Registered under the module's own `players` settings namespace (see
[docs/development/settings.md](../../development/settings.md)) - the first
built-in module to actually do so.

## Database

`player_profiles` (id, last_known_name, first_join, last_seen) is an index
for the Offline/Search/Recently-Seen lists, not the source of truth for any
live field - see the "Player Browser" section above. `last_seen` is
written when a player joins and when they leave. Created by
`PlayerProfileMigration` (version 1000); `PlayerProfileIndexMigration`
(version 1001) adds indexes on `last_known_name` and `last_seen` for the
sort/order-by paths. Name search is a case-insensitive substring match
(`LIKE '%term%'`), which can't use an index - accepted at the expected scale
of "unique players who ever joined a server", not a huge event log.

## Commands

`/admin player`, `info` (`/seen`), `heal`, `feed`, `extinguish`, `fly`,
`gamemode` (`/gm`), `speed`, `tp` (`/tpto`), `tphere`, `invsee`, `endersee`,
`clearinv` - see [commands.md](../commands.md#players).
