# Worlds

The Worlds module is a world browser, profile viewer, and world-control
toolkit built entirely on the existing Module/GUI/Action/Audit/Permission
infrastructure - no shortcuts specific to a built-in module (see docs/development/architecture-rules.md's
"Built-in Modules Stay Extension-Friendly"). Every mutation is an
`Action` run through `ActionExecutor`, so it is permission-checked and
audited the same way regardless of frontend.

Open via `/admin` → **Worlds** (needs `universaladmin.worlds.view`).

Everything this module reads or changes - spawn, border, gamerules,
difficulty, time, weather - is already Minecraft/Bukkit-persisted
(`level.dat`, written by vanilla's own save routine). There is **no**
UniversalAdmin database table for any of it; every action is a thin,
permission-checked, audited wrapper around a `World`/`WorldBorder` call.

## World Browser

One tile per currently **loaded** world (`Bukkit.getWorlds()` - never a
file-system scan, deliberately no world file manipulation in the core),
showing its name, environment, players, loaded chunks, entities, difficulty,
time and weather. Click a tile to open its profile. More worlds than fit in
one window get pages.

## World Profile

Three rows. **World** only tells: name, environment, players, chunks,
entities and where the spawn is. **Settings** shows what each one is now, and
a click changes it: time, weather, difficulty, world border, game rules and
the spawn. **Go there** takes you to the spawn. The Nether and the End have no
day and no weather, so those two are grey there. **Seed is shown only if the
viewer holds `universaladmin.worlds.view.seed`** - a separate permission from
`.view`, and the seed is never even attached to the read snapshot when the
viewer lacks it (the same "don't even attach it" pattern
`GetPlayerIpAddressAction` uses for a player's IP address), not just hidden
in the renderer.

## World Actions

| Action | Node |
|---|---|
| Teleport admin to world spawn | `worlds.teleport` |
| Move the world spawn here | `worlds.spawn.set` |
| Set the time (morning, noon, evening, night, or an own one like `14:30`) | `worlds.time.set` |
| Set weather (Clear/Rain/Thunder) | `worlds.weather.set` |
| Set difficulty (Peaceful/Easy/Normal/Hard) | `worlds.difficulty.set` |
| World Border management (center/size/damage/warning) | `worlds.border.manage` |
| Gamerule management (any rule) | `worlds.gamerule.manage` |

**Moving the spawn asks first** and names the old and the new point: after
the click nothing in the game shows where it was. You have to stand in that
world; elsewhere the button is grey. The answer in the chat has a button that
puts the old spawn back.

## Gamerules

Read **dynamically** from the Bukkit API - `World#getGameRules()` enumerates
every rule name the server currently knows, nothing is hardcoded. A future
Minecraft version that adds a new gamerule shows up here with **no code
change**.

Each rule's declared type (`GameRule#getType()`) decides the edit widget:

- **Boolean** rules toggle in place on click - a lime dye is on, a grey one off.
- **Integer** (and any other type a future Minecraft version introduces -
  "weitere Typen entsprechend API") open a text prompt for the new value.

The list shows each rule by the name the game itself has for it, in your
client's language, with the technical name for commands below; the rules most
people look for (keep the inventory, creeper damage, day and night) come first.
There is no question before a change. The chat says what the rule was before,
with a button to **undo** it, for ten minutes.

A value the rule cannot have (`yes`, `3o`, `2.5`) is refused - the server
itself would turn it into `false` or `0` and call that a success. Minecraft
1.21.11 renamed the rules (`keepInventory` is `keep_inventory` now, some have
an entirely new name); tab completion and the list show the names your
version uses, and the old spelling still works in the command where only the
spelling changed.

Setting a rule goes through `World#setGameRuleValue(String, String)`, the
untyped string-based setter - the one fully generic mechanism that needs no
per-rule branch. (This method, and its `getGameRuleValue`/`GameRule.getByName`
counterparts, are flagged deprecated-for-removal on newer Paper API builds;
their typed replacement chain is *equally* flagged deprecated on the same
build with no documented alternative yet, so this module deliberately keeps
using the well-documented, still-functional string API rather than guess at
undocumented pre-release replacement semantics - see the `@SuppressWarnings`
notes on `SetGameRuleAction`/`WorldGameRulesListPage`.)

## World Border

Everything `org.bukkit.WorldBorder` exposes ("soweit API"): center, size
(with an optional gradual transition, in seconds), damage amount, damage
buffer, warning distance, and warning time. Four buttons show what is set -
centre, size, damage, warning - and each opens a form with one field per value ([ADR 0023](../../architecture/decisions/0023-dialog-forms.md)):
the center as X and Z (or "use my current position"), the size with a
transition slider (0-600 seconds; longer ones with `/admin world border`),
damage amount and buffer, warning distance and time.

Values Minecraft does not allow are refused with the limit: 1 to 59,999,968
blocks for the size, 29,999,984 blocks from 0 for the centre, no negative
damage, distances or times. "Use my current position" and "Set Spawn" need
you to be in that world.

## Dangerous Features (out of scope)

**Not implemented, deliberately:** delete world, clone world, reset world.
These are genuinely destructive, file-level operations this module
deliberately does not perform - no world file manipulation in the core.
They belong in a future "Advanced World Manager" extension, not the core.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.worlds.view` | op | Open the world browser and profile pages |
| `universaladmin.worlds.view.seed` | op | View a world's seed |
| `universaladmin.worlds.teleport` | op | Teleport to a world's spawn |
| `universaladmin.worlds.spawn.set` | op | Set a world's spawn point |
| `universaladmin.worlds.time.set` | op | Set a world's time |
| `universaladmin.worlds.weather.set` | op | Set a world's weather |
| `universaladmin.worlds.difficulty.set` | op | Set a world's difficulty |
| `universaladmin.worlds.border.manage` | op | Manage a world's border |
| `universaladmin.worlds.gamerule.manage` | op | Change a world's gamerules |

See [docs/user/permissions.md](../permissions.md) for how these fit into
the platform-wide list, and [docs/architecture/actions.md](../../architecture/actions.md)
for how a node on `ActionDefinition.Builder#permission(...)` gets enforced.

## Database

None. Every field this module reads or writes already lives in Bukkit/
Minecraft's own persisted world state - see the module overview above.

## Commands

`/admin worlds` and `/admin world [world] info|tp|time|weather|difficulty|setspawn|border|gamerule` -
see [commands.md](../commands.md#worlds). A world name with spaces in it is
typed as it is: `/admin world My World time day`.
