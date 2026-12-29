# Performance

The Performance module is monitoring and diagnostics only - it is
deliberately **not** an aggressive "lag cleaner" that acts on the server on
its own. Everything it shows comes from standard, reliable Paper/JVM APIs
(`Server#getTPS()`/`getAverageTickTime()`, `World#getChunkCount()`/
`getEntities()`, `Runtime`), sampled on a timer and cached - never
recomputed on every GUI render. The one mutating operation it offers,
Entity Clear, is narrow, filtered, previewed, and confirmed - see below.

Open via `/admin` → **Performance** (needs `universaladmin.performance.view`).

## Sampling and caching

`PerformanceSamplingService` takes one sample every
`core.performance.refresh-interval` (default `5s`, 1s-10m,
**requires a restart** to change) via a single repeating Bukkit task -
never on GUI render, never on the main thread outside that scheduled tick
(reading `World#getEntities()` across every loaded world is not free; doing
it on every menu open would be exactly the "teure Berechnungen bei jedem
GUI Render" this module is built to avoid). The very first sample is taken
synchronously during `onEnable`, so the dashboard has real numbers
immediately rather than showing zeroes until the first scheduled tick.

Every GUI page reads the cached snapshot; `PerformanceSamplingService` is
also registered in the platform's `ServiceRegistry` for any other module
that wants a read-only look at current server load.

## Dashboard

Read-only, one tile each:

- **TPS** - 1/5/15 minute averages (`Server#getTPS()`)
- **MSPT** - average milliseconds per tick (`Server#getAverageTickTime()`)
- **Used / Max Memory** - `Runtime#totalMemory() - freeMemory()` / `maxMemory()`, plus percentage
- **Players online**
- **Loaded chunks** - summed across every loaded world
- **Entities** - summed across every loaded world, **players excluded** (see "Players are not entities" below)
- **Worlds**
- **Uptime**

The TPS tile also shows a short in-memory trend average (see "History"
below) when at least one sample exists.

Below TPS, MSPT and memory a pane says whether the value is good, close to
the limit or past it - the limit is the one the staff alerts use - and, when
it is not good, what helps.

## World Performance

One tile per currently loaded world: players, loaded chunks, entities. A
click shows where the most entities of that world are. Same
already-in-memory list as the Worlds module's World Browser, with pages once
there are more worlds than slots.

## Entities

Two rows. The first one is for looking:

- **By kind** - every currently loaded entity type with its number, the most
  first. A click shows where the most of them are.
- **By world** - the World Performance page above.
- **Where the most are** - the fullest places of the server, whatever is
  there. Item frames, paintings, armor stands and holograms do not count:
  hundreds of them in one place cost nothing.

A *place* is a chunk. Each one says how many entities it has, of which kinds
and at which coordinates; a click teleports you there
(`universaladmin.performance.teleport`). It is counted when the page opens.
On the page of one kind there is also a button that removes that kind
everywhere - look first, then decide.

The second row, for holders of `universaladmin.performance.entity-clear`, is
for clearing up. Every button has the number of what would go in its name:

| Button | Goes | Stays |
|---|---|---|
| Items on the ground | all dropped items | items with a name, and those a shop plugin shows |
| Monsters | everything that spawns again by itself | bosses, zombie villagers, monsters with a name or in a boat or minecart, those that guard a structure (elder guardians, shulkers, piglin brutes, evokers, vindicators) |
| Animals | animals, fish and bats - **the cows and chickens of your players' farms, too** | tame and leashed ones, and whatever has a name, a saddle, a harness, armor or a chest |
| Empty minecarts | plain minecarts nobody sits in | those with a villager in them, with a chest or a hopper |
| All of it | the four above | villagers, golems, boats, armor stands and everything above |

### Players are not entities

`World#getEntities()` technically includes players, but every count in
this module (dashboard, per-world, by-type, by-world) explicitly excludes
them - they already have their own "Online Players" tile and permission
model, and folding them into "Entities" would make every one of these
numbers misleading about what's actually contributing to entity-related
lag.

## History

A short, bounded, in-memory-only window (`PerformanceHistory`, 120 samples
- about 10 minutes at the default 5s interval) of TPS/MSPT/memory samples,
used today for the dashboard's "5m avg TPS" line. **Not persisted** - see
ROADMAP.md: long metric history and real charts are a future web-app
feature, not part of this core version.

## Alert Hooks

`PerformanceSamplingService` checks three thresholds after every sample and,
on a breach, notifies every online player holding
`universaladmin.performance.view` who has not switched the alert off for
themselves (`/admin alerts performance off`, see
[Alerts for staff](../alerts.md)) via `NotificationService#notifyStaff` -
the same interface a future Discord/web-push channel would implement,
rather than a bespoke transport for this module:

| Alert | Setting | Default |
|---|---|---|
| TPS below threshold | `performance.alerts.tps-threshold` | `18.0` |
| MSPT above threshold | `performance.alerts.mspt-threshold-ms` | `50.0` |
| Memory above threshold | `performance.alerts.memory-threshold-percent` | `90.0` |

An alert of one kind fires at most once per `performance.alerts.cooldown`
(default `5m`) - whether the threshold stays breached or the value swings
around it, as memory does with every garbage collection. If nobody gets it -
nobody with the permission is online, or all of them have switched it off -
the same line is written to the console, just as often. This is
deliberately simple, not a full alert engine (no escalation levels, no
acknowledgement, no per-recipient preferences).

## Entity Clear

Deliberately narrow, per its design constraints - never all entities
indiscriminately, never players, dangerous/valuable types excluded by
default, filter + live preview + confirmation + audit every time:

- **Never players.** Hard-coded in `EntityClearFilter`, not just a GUI
  convention - `ClearEntitiesAction` itself refuses to touch a `Player`
  regardless of what a caller requests.
- **Protected types excluded by default.** `performance.entity-clear.protected-types`
  (default: villagers, wandering traders, armor stands, item frames, glow
  item frames, paintings, the ender dragon, the wither, allays) are always
  stripped from the requested type set before anything runs - a caller
  cannot opt back into removing a protected type by asking for it directly.
- **What plainly belongs to somebody is always skipped**, regardless of
  type: named, tamed and leashed entities, whatever a player rides or has put
  a saddle, a harness, armor or a chest on, chest boats, chest and hopper
  minecarts with something in them (also a mineshaft's chest nobody has
  opened yet), minecarts and boats with anybody in them, and NPCs of other plugins
  (metadata key `NPC`, as Citizens sets it). So is what was meant to stay: a
  monster in a boat or minecart, as iron farms need them, a zombie villager
  being cured, and an item nobody can pick up, as shop plugins show them. A
  config typo should not be the only thing standing between a lag-cleanup
  click and someone's named pet.
- **The command's `all` leaves out what is placed on purpose** - holograms and other
  display entities, interaction and marker entities, mannequins, end
  crystals, leash knots. They can still be cleared as a type of their own.
- **Filter.** The groups above, a single kind on its own page, or with the
  command also for one world:
  `/admin entities clear <type|items|monsters|animals|minecarts|all> [world] confirm`.
  The command's `all` is more than the menu's "All of it": everything that is
  not protected, including boats and golems.
- **Monsters that would never despawn** - bred, placed by a plugin or a map,
  or holding something they picked up, which is what piles up in mob farms -
  are removed as well, and the preview says how many of them there are.
  (A [scheduled clean-up](schedule.md#clean-up) keeps them: nobody looks at
  a preview at 4 in the morning.)
- **Preview count.** Shown in the confirmation dialog, computed by the exact
  same `EntityClearFilter` predicate the action itself uses (via
  `PerformanceSamplingService#previewClear`) - what a player confirms
  is what actually happens, never an approximation.
- **Confirmation.** A dangerous `ConfirmationDialog`, same as
  shutdown/restart/ban.
- **Audit.** Every clear runs through `ActionExecutor` like any other
  action - actor, the effective type set, world scope, and removed count
  are all on the resulting audit entry, never a bespoke log line.

Permission: `universaladmin.performance.entity-clear`.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.performance.view` | op | View performance diagnostics (dashboard, world/entity breakdown); also who receives alert notifications |
| `universaladmin.performance.teleport` | op | Teleport to the places with the most entities |
| `universaladmin.performance.entity-clear` | op | Clear non-player entities matching a filter, with preview and confirmation |

See [docs/user/permissions.md](../permissions.md) for how these fit into
the platform-wide list.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `core.performance.refresh-interval` | `5s` | How often the dashboard/world/entity caches refresh (1s-10m). **Requires a restart.** |
| `performance.alerts.tps-threshold` | `18.0` | TPS (1-minute average) below which a staff alert fires |
| `performance.alerts.mspt-threshold-ms` | `50.0` | Average MSPT above which a staff alert fires |
| `performance.alerts.memory-threshold-percent` | `90.0` | Used/max heap memory percentage above which a staff alert fires |
| `performance.alerts.cooldown` | `5m` | Minimum time between two alerts of the same kind |
| `performance.entity-clear.protected-types` | see above | Entity types Entity Clear always refuses to remove |

`core.performance.refresh-interval` predates this module's real
implementation and stays a `core`-namespaced setting; everything else above
is registered under the module's own `performance` settings namespace (see
[docs/development/settings.md](../../development/settings.md)). None of the
new settings require a restart.

## Limitations

- No long-term metric history or charts - see "History" above; that is
  intentionally a future web-app feature, not this core version.
- Clearing up has no per-world scope in the menu (all loaded worlds
  only) - the command has one.

## Commands

`/admin perf` (`/lag`) and `/admin entities [clear <type|all> [world] confirm]` -
see [commands.md](../commands.md#performance).
