# UniversalAdmin MiniMOTD

Source and releases: [universaladmin-mc/universaladmin-minimotd](https://github.com/universaladmin-mc/universaladmin-minimotd).

The official extension for [MiniMOTD](https://modrinth.com/plugin/minimotd):
the server list shows a maintenance text of your own, with the expected end
if you like, and vanished staff are not given away.

## Setup

1. Install MiniMOTD on the server. Tested with 2.2.5 on Paper 1.21.7,
   1.21.11, 26.3 and 26.4.1.
2. Put `universaladmin-minimotd-<version>.jar` from the
   [GitHub releases](https://github.com/universaladmin-mc/universaladmin-minimotd/releases) into
   `plugins/` (it needs UniversalAdmin 2.0 or newer).
3. Restart. `/admin modules` lists **MiniMOTD**.

Without MiniMOTD the extension does the same for the text from
`server.properties`. Behind Velocity or BungeeCord, read
[In a network](#in-a-network) first.

UniversalAdmin 2.5 already shows
[maintenance in the server list](../user/modules/server.md#maintenance-mode)
and leaves vanished players out on its own. But if MiniMOTD sets a text,
that text stays, and only the word in place of the player count appears. The
extension brings the two together and adds the expected end, an icon and a page
in the menu.

## Maintenance text

While this server or the network is in maintenance, the server list shows two
lines of their own and "Maintenance" in place of the player count. When it
ends, MiniMOTD's texts are back at once. The usual text, icons and player
limit are still set in `plugins/MiniMOTD/main.conf`.

The texts are [MiniMessage](https://docs.papermc.io/adventure/minimessage/format/).
Until you change them they are in the server's language (English or German).
These are filled in:

| In a text | |
|---|---|
| `<reason>` | The reason staff gave when they switched maintenance on |
| `<end>` | The expected end, e.g. `18:30` |
| `<remaining>` | The time until then, e.g. `2 h 10 min` |

- **The reason** is not in the default text, because UniversalAdmin shows it
  to staff only. Add `<reason>` if yours are meant for everybody.
- **The expected end** is something you say once maintenance is on:
  `/admin minimotd end 2h30m`, `/admin minimotd end 18:30`, or in the menu. It
  does not end the maintenance - that is what the
  [schedule](../user/modules/schedule.md) is for.
- **An icon of its own:** put a PNG of 64 x 64 pixels at
  `plugins/UniversalAdminMiniMOTD/maintenance.png`. It needs no restart.

- **Links and hover texts** are left out, nobody can click them in the server
  list. A text that is far too long for two lines is cut.

With "Maintenance" in place of the player count the game shows the server as
if it had another version. Staff can still join.

## Vanish

Vanished players are not counted, and their names are not in the list over
the player count: another visible player takes the free place. MiniMOTD's fake
players and "just x more" start from the corrected number. There is no setting
for it.

## Menu

`/admin` → **Server list** shows the entry as players see it now and as it
looks during maintenance. The maintenance text, the expected end and reloading
MiniMOTD are there, too.

## Commands

| Command | What it does |
|---|---|
| `/admin minimotd` | Opens the page; on the console the same as `status` |
| `/admin minimotd status` | What is on, and the maintenance text |
| `/admin minimotd maintenance <on\|off>` | The maintenance text in the server list |
| `/admin minimotd end <time\|none>` | When maintenance should be over: `2h30m`, `18:30`, `none` |
| `/admin minimotd reload` | Makes MiniMOTD read its files again |

`/minimotd` stays MiniMOTD's own command. Maintenance itself is switched with
`/admin maintenance`.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.minimotd.view` | op | See the page and the status |
| `universaladmin.minimotd.maintenance` | op | Switch the maintenance text on and off |
| `universaladmin.minimotd.texts` | op | Change the maintenance text |
| `universaladmin.minimotd.end` | op | Set the expected end |
| `universaladmin.minimotd.reload` | op | Reload MiniMOTD |

With UniversalAdmin 2.6 or newer the [staff ranks](../user/team.md#in-the-extensions)
bring them along: admins have all but the last one, owners that one as well. After
an update that is so once you [say so](../user/team.md#give-more-or-less). How many
players are vanished is only shown to those who see them anyway
(`universaladmin.bypass.vanish`).

## Settings

In-game on the page **Server list**, under `/admin` → Settings → minimotd, or
in `config.yml`:

| Key | Default | Meaning |
|---|---|---|
| `minimotd.maintenance.show` | `true` | Show the maintenance text for as long as maintenance is on |
| `minimotd.maintenance.line-1` | `<gold><bold>Maintenance` | First line |
| `minimotd.maintenance.line-2` | `<gray>We will be back soon.` | Second line |
| `minimotd.maintenance.line-2-with-end` | `<gray>Back in about <white><remaining>` | Second line while the expected end is known; empty = always the other one |
| `minimotd.maintenance.instead-of-player-count` | `<red>Maintenance` | In place of the player count; empty = the player count stays |

Leave both lines empty to keep MiniMOTD's text and only replace the player
count. With this extension, UniversalAdmin's own
`maintenance.show-in-server-list` has no effect.

## In a network

Behind Velocity or BungeeCord players see the entry of the proxy, and what
this extension does on a Paper server does not reach it. The page says so.

- **Maintenance:** while the *network* is in maintenance, UniversalAdmin's own
  plugin for the proxy answers with its text (`maintenance-check.motd`, see
  [network guide](../user/network.md#maintenance)). With MiniMOTD on the proxy,
  use version 2.5 or newer of that plugin: it answers after MiniMOTD.
- **Vanished players:** MiniMOTD on the proxy counts and names every player
  the proxy knows. This extension cannot change that.
- **Velocity** can pass on the entry of a server (`ping-passthrough` in
  `velocity.toml`). With `description` or `all`, and without MiniMOTD on the
  proxy, players see this extension's text.

This follows from the source of the plugins and has not been tried with a
proxy yet. With `proxy-protocol: true` in `config/paper-global.yml` the server
answers only the proxy, and the page says so, too.

## Limits

- The query protocol (`enable-query` in `server.properties`, off by default)
  still names everybody. Some server list websites use it.
- MiniMOTD's own texts cannot be edited in the menu, only reloaded.

Every change has an entry in the audit log, the expected end with date and
time.
