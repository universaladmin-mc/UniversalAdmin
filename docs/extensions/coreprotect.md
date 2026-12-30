# UniversalAdmin CoreProtect

Source and releases: [universaladmin-mc/universaladmin-coreprotect](https://github.com/universaladmin-mc/universaladmin-coreprotect).

The official extension for [CoreProtect](https://www.coreprotect.net/): who
broke, placed, opened or took what, from a player's profile or from the place
of a report - and rollbacks that always show a preview first and can be taken
back with a click.

## Setup

1. Install CoreProtect 25.0 or newer. `api-enabled` in its `config.yml` must
   be `true`, which is the default.
2. Put `universaladmin-coreprotect-<version>.jar` from the
   [GitHub releases](https://github.com/universaladmin-mc/universaladmin-coreprotect/releases) into
   `plugins/` (it needs UniversalAdmin 2.4 or newer).
3. Restart. `/admin modules` lists **CoreProtect**.

A new Minecraft version usually needs a new CoreProtect: 25.0 starts on
Minecraft up to 26.3, but not on 26.4 yet. If CoreProtect is missing, too old
or busy deleting old entries, the menus stay and say what is the matter.

## Looking things up

- **What did they do?** on a player's profile: blocks broken and placed,
  creatures killed, containers opened, items taken out and put in - newest
  first. The same thing done several times within a minute is one line ("64x
  Stone broken"). There are filters for the kind, the time and the place.
- **What happened there?** on the page of a [report](../user/modules/reports.md):
  who did what around the place where the report was made, reaching back at
  least a day before it. Not only the reported player - often it was somebody
  else.
- **`/admin blocks here`:** the same for where you stand.

A click on an entry teleports you there, a right click shows what else
happened around it. Lookups run in the background and never hold up the
server.

## Rollbacks

**Block log** in `/admin` has forms to roll back and to restore, with player,
time and radius.

1. **The preview** says how many blocks come back and vanish, of which kinds,
   in which area and between which heights - and how many of them other players
   have changed since. CoreProtect goes by the entries of its log alone: what
   is rolled back already is set once more, and the preview says how much that
   is.
2. **The confirmation** repeats these numbers. Nobody can start a rollback
   without having seen a preview, and a preview is good for ten minutes. If
   more has happened there by then, nothing is changed and you get the new
   numbers.
3. **A second question** follows if something would be lost for good, and says
   how much: blocks that other players have built or changed there since, and
   places where contents would be lost, whoever put them there. Contents are
   what is in a container, a frame, a lectern, a hive or a cauldron, on an
   armor stand or on a sign. In chunks that are not loaded nobody looks; places
   there are counted separately, as there may be contents. None of this comes
   back when you take the rollback back.
4. **The way back:** a button takes the rollback back, also if the player has
   another name by then. The menu keeps the last 27, also after a restart, and
   also one that stopped in the middle. If that was itself a way back, take it
   back first, then the rollback before it; the menu says which one.

Only one runs at a time on the whole server. It changes the world on the main
thread, as with CoreProtect's own command, so a very large one can be felt
for a moment; `coreprotect.rollback.max-entries` is the limit for that.

**After a ban for griefing** whoever banned gets a line in the chat, to look up
what the player did or to fill in a rollback. Nothing happens on its own.

## Commands

| Command | What it does |
|---|---|
| `/admin blocks` | The menu: look up, roll back, and take back earlier rollbacks |
| `/admin blocks <player> [time]` | What a player did, e.g. `/admin blocks Nick 3d`; also `#tnt`, `#fire`, ... |
| `/admin blocks here [radius] [time]` | What happened around you |
| `/admin blocks rollback [player]` | The form for a rollback |
| `/admin blocks restore [player]` | The form for a restore |
| `/admin blocks undo [number]` | The preview of taking back a rollback, by default the last one |

They work in the game, not on the console. `/co` stays CoreProtect's own command.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.coreprotect.lookup` | op | See broken and placed blocks and kills |
| `universaladmin.coreprotect.containers` | op | In these lookups, also see opened containers and items taken out or put in |
| `universaladmin.coreprotect.teleport` | op | Teleport to an entry |
| `universaladmin.coreprotect.rollback` | op | Roll back and restore what one player did |
| `universaladmin.coreprotect.rollback.everybody` | op | With the one above: the same without naming a player, for causes such as `#tnt`, and for players only CoreProtect remembers |

With UniversalAdmin 2.6 or newer the [staff ranks](../user/team.md#in-the-extensions)
bring them along: helpers have the lookup, moderators containers and teleport as
well, admins `rollback`, and only owners `rollback.everybody`. After an update
that is so once you [say so](../user/team.md#give-more-or-less). Whoever may not
act against somebody cannot roll back their blocks either.

A lookup shows everything the log has, with name, time and coordinates: also
what vanished staff did, and also to those who may not teleport there. If your
helpers should not know that, set `universaladmin.coreprotect.lookup` to `false`
for them.

## Settings

In-game under `/admin` → Settings → coreprotect, or in `config.yml`:

| Key | Default | Meaning |
|---|---|---|
| `coreprotect.lookup.radius` | `10` | How far a lookup around a place reaches at first, in blocks to each side (at most 250) |
| `coreprotect.lookup.time-limit` | `20s` | A lookup that takes longer is given up |
| `coreprotect.lookup.entries` | `1000` | How many entries are read at once; older ones follow with a click |
| `coreprotect.rollback.max-time` | `7d` | How far back a rollback or restore may go |
| `coreprotect.rollback.max-radius` | `50` | How far it may reach, in blocks to each side (at most 250) |
| `coreprotect.rollback.max-entries` | `20000` | How many entries of the log it may be about |
| `coreprotect.after-ban.offer` | `true` | Offer a lookup after a ban for griefing |
| `coreprotect.after-ban.words` | `grief`, `vandal`, `destroy`, `zerstör` | A ban is for griefing if its reason contains one of these |

## Limits

- Rollbacks are about blocks only: CoreProtect does not offer the contents of
  containers to other plugins. Chests, frames and armor stands come back empty.
  The preview has a button that puts CoreProtect's own command for the items
  into your chat.
- Contents are lost as soon as what they are in vanishes. CoreProtect does the
  entries of its log one by one, so this also goes for a chest that is there
  again at the end, and for the other half of a double chest. What is back
  already and is only set once more keeps its contents if it is a container, an
  armor stand, a campfire or a sign. Frames are replaced by empty ones, and
  lecterns, jukeboxes, chiseled bookshelves, cauldrons, composters, respawn
  anchors and hives with honey go back to what the log says. The second
  question counts all of this, and rather too much than too little: the text of
  a sign may come back.
- A door, a bed or a tall plant comes back with its other half, over whatever
  is there now. CoreProtect does not know which side a frame hung on, so all
  frames and paintings in the same spot go along. Both are counted, too.
- Not counted are settings such as the delay of a repeater, the name and pose
  of an armor stand, and what only hangs on a block that vanishes: a frame
  falls off as an item, a sign stays in the air.
- CoreProtect writes its log with a short delay. A block that somebody places
  in the last second before your yes may be missing in the numbers, and is
  overwritten all the same.
- CoreProtect knows players by the name everybody saw at that moment. What
  somebody did under a [nick](../user/modules/nick.md) is listed under the nick, not under their own
  name: look up both. While somebody wears a nick, whoever may see through
  nicks gets both at once.
- Tried with CoreProtect 25.0 on DuckDB, its default for a new installation,
  and on SQLite. MySQL and ClickHouse should work the same, but are not tested.
- Chat messages, commands and the texts of signs are in CoreProtect's log,
  too, but are never shown here.
- If CoreProtect's database is busy, the menu says that it did not answer -
  never that nothing happened.

The audit log has every rollback and restore, also one that stopped in the
middle: who did it, about whom, where, and the numbers. Only if the server
crashes or is killed meanwhile, the entry is missing there; the block log menu
still has it. CoreProtect is a separate plugin with a license of its own;
nothing of it is in this jar.
