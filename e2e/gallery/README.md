# Pictures of every menu

Fills a real Paper server, clicks through everything that can be reached from
`/admin` and draws each page with all names and descriptions - to judge the
menus without playing, or to see what a change did to them.

```bash
./gradlew shadowJar        # the plugin to look at
npm --prefix e2e ci        # once
node e2e/gallery/run.mjs
```

| Option | Meaning |
|---|---|
| `--lang en` | Only one language; `en,de` without it |
| `--out <folder>` | Where the result goes; `e2e/.server/gallery/` without it |
| `--render` | Only draws again what the last run read, without a server |

`E2E_JAR=path/to/universaladmin-core.jar` shows another build, e.g. a release.

## What it needs

- Node.js 22.13 or newer and a JDK 21, as the
  [end-to-end tests](../README.md) do. Paper comes from the same cache.
- 2.5 GB of free memory: the server takes 1.2 GB, next to it are eight
  clients. With less it waits until there is enough.
- One of the ports 25700 to 25709. The server listens on 127.0.0.1 only.
- For the pictures Chrome, Chromium or Edge. It is started without a window
  and with an empty profile of its own; `CHROME_PATH` names one that is not
  found. Without a browser there is everything but the pictures.

## How long it takes

About half an hour for both languages: 16 minutes to find every page in the
first one, 5 to go the same ways in the second, the rest for filling the
server, the pages in other states and drawing. `--render` takes about a
minute. Not part of the CI. Not at the same time as the end-to-end tests:
they clear the folder of its server.

## What comes out

| File | Content |
|---|---|
| `map.md` | Which page leads where, how many clicks it is away, where "Back" goes wrong, which buttons act at once or do nothing, texts too long for a screen, `*Page` classes that were not reached |
| `<language>/index.html` | Every page and every form, in one file |
| `<language>/png/` | The same as pictures; `pictures.json` says which page is on which |
| `<language>/json/` | One file per page: how it was reached and what is in every slot |
| `<language>/network.json`, `extra.json` | What was read, for `--render` |

The number of a page is the same in every file and language of a run, but not
in the next run: which animals stand around is chance, and each kind has a
page of its own. A name with a dotted underline is translated by the player's
own game (items, effects, game modes) and always English here.

"Extra" are pages in other states: with maintenance, chat lock, whitelist,
vanish and so on switched on, and on a server without a network.

## How it works

- `content.mjs` fills the server: players, punishments, reports, notes,
  whitelists, inventory backups, worlds, a network that is only pretended.
- `plugin/` is a plugin for this server only. It says which page is open,
  and while the crawler looks it refuses every action a click would run and
  notes its name - so nothing is banned, cleared or stopped. It uses internal
  classes of UniversalAdmin: the first place to look if a run fails after
  something was moved.
- `crawl.mjs` clicks, breadth first: every button of a page, of a list one
  entry of each kind, and each form once with sample answers. On a
  confirmation it only clicks "Cancel".
- `render.mjs` and `browser.mjs` draw, `map.mjs` writes the map.

A new page shows up on its own once a button leads to it. If it is empty,
give it something to show in `content.mjs`.

## Not covered

- Menus of the extensions.
- What only staff without all permissions see: the crawler is an operator.
- More than five looks of the same page; the number that was left out is
  written next to it.
