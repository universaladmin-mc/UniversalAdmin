# Screenshots for the galleries

Takes the pictures of a Modrinth gallery in the real game: a Paper server with
some made-up players and the ordinary Minecraft client, whose frames are saved
as they are. Nothing is drawn or edited afterwards. Every project has the same
place, light, size and names, so that the galleries look alike.

```bash
cd e2e
npm ci
node screenshots/run.mjs --jar ../build/libs/universaladmin-core-2.5.0.jar
node screenshots/run.mjs universaladmin-tab --jar ../build/libs/universaladmin-core-2.5.0.jar --jars ~/gallery-jars
```

The first word is the project, a file in `projects/`; without one it is
UniversalAdmin itself. `--jar` is needed for the others, too, to compile the
helpers. A run takes two to five minutes and needs 3 GB of free
memory. Run only one at a time.

| Project | Jars it needs in the folder of `--jars` |
|---|---|
| `universaladmin` | - |
| `universaladmin-more` | -; pictures the gallery does not have, for guides and announcements |
| `universaladmin-coreprotect` | CoreProtect (`CoreProtect-CE`) and its libraries (see below), the extension |
| `universaladmin-minimotd` | MiniMOTD (`minimotd-paper`), the extension |
| `universaladmin-placeholders` | PlaceholderAPI, TAB, the extension (`universaladmin-placeholderapi`) |
| `universaladmin-tab` | TAB, the extension |
| `universaladmin-vault` | Vault, EssentialsX, the extension |
| `universaladmin-voicechat` | Simple Voice Chat for the server (`voicechat-bukkit`) and for the client (`voicechat-fabric`), the extension |
| `universaladmin-worldguard` | WorldEdit (`worldedit-bukkit`), WorldGuard (`worldguard-bukkit`), the extension |
| `withfriends`, `lightblockcrafting` | The plugin itself; these run without UniversalAdmin |

A plugin that downloads libraries at its first start cannot do so here. Put
them into `libraries/` in the folder of `--jars`, as a server that has started
with this plugin has them in its own `libraries/`: for CoreProtect 25.0 that is
`org/duckdb`.

The pictures (1920×1080) are in `e2e/.server/screenshots/<project>/`, numbered in
the order of the gallery. `gallery.json` next to them has the title and the
description of each picture and says which one is the featured one. A picture
that could not be taken is named together with what was on the screen instead;
the others are there all the same.

| Option | |
|---|---|
| `--jar <file>` | The UniversalAdmin to show. Without it the newest one in `build/libs`. |
| `--jars <folder>` | The other plugins and mods the project needs, named `<name>-<version>.jar`; the newest version is taken. Also `E2E_PLUGIN_JARS`. |
| `--out <folder>` | Where the pictures go. |
| `--only <part of a name>` | Only these pictures, can be repeated: `--only report --only ranks`. The others of an earlier run stay. |
| `--launcher <folder>` | See below. Also `E2E_LAUNCHER`. |
| `--minecraft <version>` | Client and server, 26.3 by default. |
| `--paper <file>` | A Paper jar that is already here instead of the newest build. |

## What it needs

- **The client**, downloaded by [Prism Launcher](https://prismlauncher.org) or
  MultiMC: create an instance of that version and start it once. Its libraries
  and assets are only read. Neither the launcher nor an account is used, and
  the client has a folder and settings of its own (`client.mjs`).
- **Fabric** for a project with `mods`: an instance with it, started once.
- **The jars of other plugins** (`plugins` and `mods` of the project) in the
  folder of `--jars`. They are never downloaded.
- **A JDK 25**, found like for the [tests](../../docs/development/testing.md).

Client and server only talk to each other on 127.0.0.1 (ports 25900 to 25919).
The window of the client stays hidden and never takes the focus, so you can go
on working; if it became visible, the run would stop. The client has no
microphone either, also not with a voice chat mod: if it could reach one, it
would end.

## Changing something

- `projects/<project>.mjs` - the pictures (`shots`) with their titles and
  descriptions, and what the project needs:

  | | |
  |---|---|
  | `plugins`, `mods` | Names of the jars, on the server and in the client. |
  | `core` | `false`: a server without UniversalAdmin. |
  | `groups` | `true`: a small plugin stands in for a permission plugin behind Vault (`groups/`). It reads groups and prefixes from its `config.yml`. |
  | `config`, `properties` | Values for UniversalAdmin's `config.yml` and the `server.properties`. |
  | `history` | `true`: the server has some weeks behind it (reports, punishments, notes). |
  | `before(server)` | Before the first start, for configuration files. |
  | `setup(server)` | The server runs, nobody is there yet. |
  | `populate(server)` | The other players are there. |
  | `arrived(server, client)` | The client, too. |
  | `options`, `clientSettings` | Values for the client's `options.txt`, and files in its folder. |

- Menus are found by their title and items by their name, so a menu can change
  its layout without a change here. If a name changes, add the new one:
  `['Gamerules', 'Game rules']`.
- In every menu the mouse is on something that explains the picture. Choose it
  so that its text falls beside the menu or on empty places. The game puts it
  on the right of the mouse, or on the left if there is no room.
- A picture can also be taken from outside: `client.servers(name)` leaves the
  server and shows it in the list of servers, and a ban ends on the screen that
  tells the player. The next picture joins again on its own. Give back what
  would keep the client out (a ban, maintenance) in a `finally`.
- `server-icon.png` - the icon of the server in that list, cut out of one of
  the pictures.
- `content.mjs` - the world, who is there and what has happened.
- `shots.mjs` - what a picture can use, and how each one starts.
- `client/` - runs inside the client: starts it hidden and follows orders such
  as "mouse on this slot" or "save a picture".
- `extras.mjs` - the other players, a few packets of the protocol: they can
  break and place blocks, open containers and move stacks. `voice.mjs` is the
  voice chat of one of them. A new version can change those packets.
