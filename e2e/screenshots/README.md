# Screenshots for the gallery

Takes the pictures of the Modrinth gallery (list and texts:
[docs/release/modrinth.md](../../docs/release/modrinth.md#gallery)) in the real
game: a Paper server with some weeks of made-up history, a few other players
and the ordinary Minecraft client, whose frames are saved as they are. Nothing
is drawn or edited afterwards.

```bash
cd e2e
npm ci
node screenshots/run.mjs --jar ../build/libs/universaladmin-core-2.4.0.jar
```

That takes about three minutes and needs 4 GB of free memory. The pictures
(1920×1080) are in `e2e/.server/screenshots/`.

| Option | |
|---|---|
| `--jar <file>` | The UniversalAdmin to show. Without it the newest one in `build/libs`. |
| `--out <folder>` | Where the pictures go. |
| `--only <part of a name>` | Only these pictures, can be repeated: `--only report --only ranks` |
| `--launcher <folder>` | See below. Also `E2E_LAUNCHER`. |
| `--minecraft <version>` | Client and server, 26.3 by default. |
| `--paper <file>` | A Paper jar that is already here instead of the newest build. |

## What it needs

- **The client**, downloaded by [Prism Launcher](https://prismlauncher.org) or
  MultiMC: create an instance of that version and start it once. Its libraries
  and assets are only read. Neither the launcher nor an account is used, and
  the client has a folder and settings of its own (`content.mjs`,
  `client.mjs`).
- **A JDK 25**, found like for the [tests](../../docs/development/testing.md).

Client and server only talk to each other on 127.0.0.1 (ports 25900 to 25919).
The window of the client stays hidden and never takes the focus, so you can go
on working; if it became visible, the run would stop.

## Changing something

- `shots.mjs` - the pictures. Menus are found by their title and items by their
  name, so a menu can change its layout without a change here.
- `content.mjs` - the world, who is there and what has happened.
- `client/` - runs inside the client: starts it hidden and follows orders such
  as "mouse on this slot" or "save a picture".
- `extras.mjs` - the other players, a few packets of the protocol. A new
  Minecraft version can change those packets.
