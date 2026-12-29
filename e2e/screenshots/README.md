# Screenshots for the galleries

Takes the pictures of a Modrinth gallery in the real game: a Paper server with
some made-up players and the ordinary Minecraft client, whose frames are saved
as they are. Nothing is drawn or edited afterwards. Every project has the same
place, light, size and names, so that the galleries look alike.

```bash
cd e2e
npm ci
node screenshots/run.mjs --jar ../build/libs/universaladmin-core-2.4.0.jar
node screenshots/run.mjs universaladmin-tab --jar ../build/libs/universaladmin-core-2.4.0.jar --jars ~/gallery-jars
```

The first word is the project, a file in `projects/`; without one it is
UniversalAdmin itself. `--jar` is needed for the others, too, to compile the
helpers. A run takes two to five minutes and needs 3 GB of free
memory. Run only one at a time.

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
- `content.mjs` - the world, who is there and what has happened.
- `shots.mjs` - what a picture can use, and how each one starts.
- `client/` - runs inside the client: starts it hidden and follows orders such
  as "mouse on this slot" or "save a picture".
- `extras.mjs` - the other players, a few packets of the protocol; `voice.mjs`
  is the voice chat of one of them. A new version can change those packets.
