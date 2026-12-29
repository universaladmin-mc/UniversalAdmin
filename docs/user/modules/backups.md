# Inventory backups

"I died to a bug." "Somebody cleared my inventory." "The server crashed."
UniversalAdmin remembers what players carried and gives it back - all of
it, a part, or a single item, also to a player who is offline. Why it works
the way it does: [ADR 0030](../../architecture/decisions/0030-inventory-backups.md).

## When a backup is taken

| Cause | When | Kept per player |
|---|---|---|
| Death | before anything drops | 30 |
| Left the server | on leaving, and when the server stops | 10 |
| Joined | on joining | 10 |
| Changed worlds | with the world they left as the place | 10 |
| Interval | every `backups.interval` (off by default) | 10 |
| Before the inventory was cleared | `/admin clearinv` or the button in the menu | 10 |
| Before staff mode | before the staff tools replace the inventory | 5 |
| Before a restore | what the player carried until then | 10 |
| Taken by hand | `/admin backup <player>` | 20 |

A backup holds the inventory, armor, offhand and ender chest, level and
experience, health and food, the game mode, place, server and time - and
for a death the death message and the killer.

- **Nothing changed, no new backup.** The items, the ender chest and the
  level are compared with the player's newest backup. A death is stored
  anyway.
- **Nothing carried, no backup** - except for a death.
- **The oldest go** when there are more than the limit of their cause, and
  all after `backups.keep-days`. A backup that is waiting to be restored
  stays.

## Commands

| Command | What it does |
|---|---|
| `/admin backups` | The newest backups of everybody |
| `/admin backups <player>` | The backups of a player - the console gets a list |
| `/admin backup <player>` | Take one now |
| `/admin restore <player>` | Shows which backups there are |
| `/admin restore <player> <id\|last\|death>` | Restore that backup, the newest one, or the one of the last death |
| `/admin restore <player> <id\|last\|death> <all\|inventory\|enderchest\|xp>` | Restore only that part |

`/invbackups` is a shortcut for `/admin backups` while `commands.shortcuts`
is on. A backup that was restored before needs `confirm` at the end, so
nobody hands it out a second time by accident.

## In the menu

`/admin` → **Inventory backups**, or **Inventory backups** on a player's
profile. The list shows cause, time, place and number of items; the hopper
filters by cause. A click opens the backup: the stored inventory, laid out
like the player's own, with the armor and the offhand below, and the ender
chest on its own page.

- **Restore everything** replaces inventory, armor, offhand, ender chest
  and experience. Health and food only go up.
- **Restore a part...** - only the inventory, only the ender chest or only
  the experience.
- **Click an item** to give the player - not you - a copy of it.
- **Teleport there** leads to where the backup was taken.

What the player carries is backed up right before a restore, so a wrong
restore is undone by restoring that backup.

Warnings on a backup are there to keep things from existing twice: the
player kept their inventory at that death (`keepInventory`), another plugin
took the drops (a grave?), it was creative mode, or it was restored before -
by whom and when.

## Offline, dead, in staff mode

If the player cannot get it right now, the restore waits:

- **Offline:** it happens about two seconds after they join. The
  player's page shows that a restore is waiting, for which backup and from
  whom; a click cancels it.
- **On the death screen:** when they respawn.
- **In staff mode:** when they leave it.

One restore can wait per player.

## In a network

Every server has its own backups and its own inventories, so a backup is
restored **on the server it was taken on**: at once if the player is there,
otherwise when they join it. Nothing from a creative or minigame server
turns up on survival, and no items arrive on a server that does not know
them. Every server's backups can be seen from all of them.

If your servers share one inventory (a synchronization plugin), choose
**Restore a part... → Everything, but on this server**. Single items can
only be handed out on the server the backup is from.

Give every server its `network.server-name`: a server without one only
learns its name when the first player has joined, and a backup from before
that belongs to a server nobody knows. (**on this server** restores it, too.)

## Good to know

- **Updating Minecraft** is fine: the items are stored in the server's own
  format, which newer versions read. Going back to an older version is not
  supported by Minecraft.
- **An item that cannot be read** (of a data pack or version that is gone)
  is shown as unreadable and left out; everything else is restored. A
  backup that cannot be read at all is never restored as an empty inventory.
- **Staff tools are never backed up** - for a player in staff mode the
  backup from before counts, and when they leave the server the one of
  their own inventory, which they get back then.
- **What is on the mouse cursor or in the 2x2 crafting grid** at that
  moment is backed up in free slots.
- **Items the player still has** are not taken into account: a restore
  replaces, it does not add. But what they put into a chest since then, or
  what still lies where they died, stays there.
- **Other plugins** that clear or replace inventories are not asked. Their
  world changes, deaths and joins are covered: the backup is taken before
  they act.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `backups.keep.<cause>` | see above | How many backups of this cause are kept per player; `0` = none are taken |
| `backups.interval` | `0s` | Also back up everybody online this often, if something changed; `0s` = off, otherwise at least `1m` |
| `backups.keep-days` | `30` | Delete backups after this many days; `0` = never |
| `modules.backups` | `true` | Switch the whole module off (restart) |

The causes are `death`, `quit`, `join`, `world-change`, `interval`,
`before-clear`, `before-staff-mode`, `before-restore` and `manual`. A cause
set to `0` keeps the backups it already has until they are too old.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.backups.view` | op | See the backups and what is in them |
| `universaladmin.backups.create` | op | Take a backup by hand |
| `universaladmin.backups.restore` | op | Restore a backup or a part of it, cancel a waiting restore |
| `universaladmin.backups.take` | op | Give a player single items out of a backup |
| `universaladmin.backups.teleport` | op | Teleport to where a backup was taken |

## Audit log

Everything staff do is audited with the player and the number of the
backup: `core:backups.create`, `core:backups.restore`,
`core:backups.restore-waiting` (a waiting restore reached its player),
`core:backups.restore-cancel`, `core:backups.take-item` and
`core:backups.teleport`. Automatic backups are not audited.
