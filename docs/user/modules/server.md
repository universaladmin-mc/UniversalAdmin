# Server

The Server module is a live dashboard plus server-wide control: broadcasts,
maintenance mode, and confirmed shutdown/restart - built entirely on the
existing Module/GUI/Action/Audit/Settings infrastructure, no shortcuts
specific to a built-in module (see docs/development/architecture-rules.md's "Built-in Modules Stay
Extension-Friendly"). Every mutation is an `Action` run through
`ActionExecutor`, so it is permission-checked and audited the same way
whether it's clicked in the GUI or run from `/admin server ...`.

Open via `/admin` → **Server** (needs `universaladmin.server.view`).

## Dashboard

Read-only, refreshed on every open/refresh click - never cached, never an
`Action` (nothing here is a mutation worth auditing):

- UniversalAdmin version, Paper build, Minecraft version, Java version
- Uptime
- Online / max players
- World count
- Used / max memory
- CPU: available processor count always shown; process CPU load shown only
  when the JVM exposes it reliably (`com.sun.management.OperatingSystemMXBean`),
  otherwise "n/a" - not every JVM guarantees this, hence "soweit zuverlässig"
- Database status (`ONLINE`/`DEGRADED`/`OFFLINE`, from `PluginStatus`)
- Enabled modules

The **Doctor** button at the bottom right opens the page that says what is
wrong with the server - see [doctor.md](../doctor.md). It needs
`universaladmin.doctor`.

## Broadcasts

Three independent actions, all gated on `universaladmin.server.broadcast`,
all MiniMessage-formatted admin-authored text (rendered via
`ComponentMessages`, same as every other in-game message; old `§` colour
codes work too):

- **Broadcast Message** - a chat message to every online player, typed in
  a multi-line field (line breaks are kept).
- **Broadcast Title** - a title/subtitle shown to every online player for a
  fixed 0.5s fade-in / 4s stay / 1s fade-out; both in one form.
- **Broadcast Actionbar** - an action-bar message to every online player.

Implemented as `NotificationService#broadcast`/`broadcastTitle`/
`broadcastActionBar` - core, platform-wide methods any future module can
reuse, not something this module hand-rolled for itself.

## Maintenance Mode

Its own persisted system (`MaintenanceState`/`MaintenanceService`), **not**
a `SettingDefinition` - unlike ordinary settings, maintenance mode must flip
instantly from a GUI click or command, and `SettingsService` is read-only at
runtime (a setting only ever changes by editing `config.yml` and reloading).
`core.maintenance.enabled`/`core.maintenance.kick-message` (`CoreSettings`)
still exist and are used as the boot-time seed/default before the persisted
state has loaded, and as the default kick message.

State: enabled, reason (admin-facing only, shown on the dashboard/audit
log - never sent to a blocked player), message (MiniMessage kick-message
override; falls back to `core.maintenance.kick-message` if blank), and an
allow-list of player names (case-insensitive) who may join anyway.

- **Enable** (`universaladmin.server.maintenance`) - one form: a reason,
  the message players who cannot join see (optional, multi-line), and
  whether to kick every currently-online player without bypass. New
  joins are denied (`PlayerLoginEvent`) with the effective kick message
  unless the joining player holds `universaladmin.bypass.maintenance` or
  their name is on the allow-list.
- **Disable** (`universaladmin.server.maintenance`) - reason/message are kept
  (so re-enabling later doesn't lose them), only `enabled` flips. The form
  starts with them the next time; `/admin maintenance on` without a reason
  uses them as they are. Emptying a field in the form removes it.
- **Allowed Players** (`universaladmin.server.maintenance`) - a
  comma-separated name list, replaced wholesale.

The same from the console or chat: `/admin maintenance on [kick] [reason]`,
`off`, `status`, `list`, `allow <player>`, `deny <player>` (see
[commands.md](../commands.md)).

**Network mode** adds a second state for the whole network
(`/admin maintenance network ...`, a second row on the GUI page,
`universaladmin.server.maintenance.network`): every server refuses players
while either its own or the network's maintenance refuses them, and
UniversalAdmin Velocity / BungeeCord refuses them at the proxy. Each server of a network
keeps its own maintenance - switching one server into maintenance leaves the
others open. Details in [network.md](../network.md#maintenance).

**Server list**: while a server without a proxy is in maintenance, its entry
in the server list shows the first two lines of the message that refused
players get, and "Maintenance" in red instead of the player count
(`maintenance.show-in-server-list`, default `true`). Until you change
`maintenance.kick-message`, the lines are "Maintenance" and "We will be back
soon."; the second one also follows a message of one line. They and the word
are `server.server-list.*` in the language files and come in the server's
language. Links and hover texts are left out in the server list, and a text
that is far too long for it is cut. The reason stays among the staff here,
too.

If a plugin for the server list sets a text of its own (MiniMOTD, for
example), that text stays and only the word instead of the player count
appears; the [UniversalAdmin MiniMOTD](../../extensions/minimotd.md) extension
brings the two together. Behind a proxy (network mode, or forwarding for
Velocity or BungeeCord switched on in Paper's configuration) nothing changes:
players see the proxy's entry - see [network.md](../network.md#maintenance).

Storage: one row per scope in `ua_maintenance` - `local` without network
mode, `server:<name>` per network server, `network` for the whole network.
Until 1.2.1 there was a single row that every server of a network shared;
the upgrade copies it to `local`, and a network server reads that until it
saves its own, so nothing changes at the moment of the upgrade.

## Shutdown & Restart

Both gated on their own permission (`universaladmin.server.shutdown` /
`universaladmin.server.restart`), both require a dangerous confirmation
(`gui.confirmations`, skippable like any other GUI confirmation), both take
an optional reason, and both support a **Cancel** action while pending - a
countdown with no way to abort would be a footgun.

**Countdown** (`server.countdown.enabled`, default `true`): when enabled,
broadcasts a warning at each of `server.countdown.broadcast-steps`'
remaining-second marks (default `60, 30, 10, 5, 4, 3, 2, 1`), then executes.
When disabled, executes immediately after confirmation (still broadcasting
one final "shutting down/restarting now" message). Every player reads these
messages in their own language. Only one shutdown/restart countdown can be
active at a time.

A restart every night, with warnings of its own, is a task of the
[Schedule](schedule.md) module; it uses the same countdown.

**Shutdown** calls `Bukkit.shutdown()` - always works, no platform caveats.

**Restart limitations.** "Restart" calls `Server#restart()`, Paper/Spigot's
own built-in restart mechanism - not a shell command. This performs a clean
shutdown, but **whether the OS process actually relaunches afterward depends
entirely on how the server was started**: a looping start script, or a
process manager/hosting panel that restarts the process on exit (many do).
On a bare `java -jar paper.jar` with no such wrapper, "Restart" behaves
exactly like Shutdown - the process exits and nothing brings it back. There
is no universal, guaranteed-real restart target across every possible Paper
deployment, so this module uses the platform's own mechanism and documents
the limitation rather than hardcoding a shell command that would only work
for some setups and silently fail (or do the wrong thing) for others.

## Commands

`/admin server broadcast <message...>`, `/admin server shutdown [reason...]`,
`/admin server restart [reason...]`, `/admin server cancel` - console's only
path to these permissions (it has no GUI). `cancel` tries to cancel a
pending shutdown first, then a pending restart, whichever (if either) is
actually active.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.server.view` | op | Open the server dashboard |
| `universaladmin.server.broadcast` | op | Broadcast messages/titles/actionbars |
| `universaladmin.server.maintenance` | op | Enable/disable maintenance mode and manage its allow-list |
| `universaladmin.server.maintenance.network` | op | The same for the whole network (network mode) |
| `universaladmin.server.restart` | op | Restart the server (confirmation/countdown) |
| `universaladmin.server.shutdown` | op | Shut down the server (confirmation/countdown) |
| `universaladmin.bypass.maintenance` | op | Join while this server's or the network's maintenance mode is enabled |

See [docs/user/permissions.md](../permissions.md) for how these fit into
the platform-wide list, and [docs/architecture/actions.md](../../architecture/actions.md)
for how a node on `ActionDefinition.Builder#permission(...)` gets enforced.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `server.countdown.enabled` | `true` | Broadcast a staged countdown before shutdown/restart, instead of running immediately after confirmation |
| `server.countdown.broadcast-steps` | `60, 30, 10, 5, 4, 3, 2, 1` | Remaining-seconds marks the countdown broadcasts a warning at |

Registered under the module's own `server` settings namespace (see
[docs/development/settings.md](../../development/settings.md)). Neither
requires a restart to take effect.

## Database

`server_maintenance_state` (`ServerMaintenanceMigration`, version 1006) is a
single-row (`id = 1`) table holding the persisted `MaintenanceState` -
`enabled`, `reason`, `message`, `allowed_players` (comma-separated, no JSON
library dependency - same reasoning as the audit log's `MetadataJson`),
`updated_at`, `updated_by`. Deliberately not a
`dev.universaladmin.storage.Repository<T, ID>` - a singleton row has no
natural `ID`, see `MaintenanceStateRepository`'s javadoc.

## Commands

`/admin broadcast` (`/bc`), `/admin server status|title|actionbar|shutdown|restart|cancel`,
`/admin maintenance on [kick] [reason]|off|status|allow|deny|list` - see
[commands.md](../commands.md#server).
