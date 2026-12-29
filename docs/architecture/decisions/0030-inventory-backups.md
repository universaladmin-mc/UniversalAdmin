# 0030 - Inventory Backups

## Status

Accepted (2.1.0). Uses the audit texts of
[ADR 0028](0028-audit-log-in-the-servers-language.md) and the network
messages of [ADR 0013](0013-network-mode.md).

## Context

Players lose items to bugs, crashes and mistakes, and staff had nothing to
give back but what the player claimed to have had. A feature that hands out
items has two ways to do harm: giving something out twice, and losing what
the player carries now. Both happen in the moments in between - a player
moves an item while the database answers, two staff members click at once,
the player quits.

## Decision

- **Copy at once, the rest in the background.** The items are cloned on the
  main thread, before anything else in the same event can change them;
  serializing, compressing and writing happen on a background thread, one
  after the other per player.
- **Paper's own bytes, per item.** Every item is written with
  `ItemStack#serializeAsBytes` - it carries the data version, and later
  Minecraft versions upgrade it when reading. An item is stored on its own,
  not the inventory as a whole: one that cannot be read or written costs its
  slot, not the backup. Paper compresses every item separately; they are
  unpacked and compressed together, which is what makes twenty similar
  shulker boxes small.
- **Unchanged means the same items in the same slots.** Compared by a
  fingerprint in the database, not by reading the last backup. The order of
  an item's components is not stable in Minecraft - it changes when a player
  is loaded again - so the fingerprint is made from sorted data.
- **One setting per cause** is switch and limit at once (`0` = none). A
  death is always stored, except a second empty one in a row: respawning in
  lava must not push the real death out.
- **A death is decided last.** The copy is made at the lowest event
  priority, before a grave plugin empties the drops; it is stored at the
  highest, when it is certain that the player dies. Whether they kept their
  inventory, or another plugin took the drops, is stored with it and shown
  as a warning.
- **Who carries a restore out is decided by the database.** The backup
  counts its restores, and the count goes up only if it still is what the
  staff member saw; a waiting restore belongs to the server that wrote its
  name on the row (`running_on`). Two staff members, or two servers, cannot
  both win.
- **Single items are counted, too** (`ua_inventory_handouts`, one row per
  slot). The row is written before the item is given, and only if the slot is
  as the staff member saw it; it is taken back if there was no room. A restore
  compares this count as well, so an item given out while somebody else looks
  at the backup does not come back a second time unnoticed. Doing it anyway is
  allowed - after a question no setting switches off.
- **Replaced in one tick, or not at all.** The current state is stored as a
  backup first. Then everything is replaced in one tick - if the player
  still carries exactly what was stored. If not, it is stored again; after
  five attempts the restore gives up and says so.
- **One backup of before, or none.** Every attempt replaces the one of the
  attempt before, and a restore that does not happen deletes it. Older backups
  are only pruned once the restore has happened: otherwise a few failing
  attempts push out exactly the backups that undo the last ones.
- **Windows are closed once, at the end.** What lies on the cursor, in the
  crafting grid or in an anvil only comes back when the window closes. The
  inventory is compared before that and again after it: one in which a plugin
  changes something every tick never gets that far, and keeps its window.
- **A restore that cannot happen now waits** in the database, at most one
  per player: offline, on the death screen, in staff mode. After a join it
  waits for `backups.restore.join-delay` (two seconds), because staff mode
  (after a crash) and synchronization plugins load inventories in the first
  moments and would overwrite it.
- **A waiting restore gives up for now.** Three rounds, ten seconds apart -
  an error of the database counts as one. Then it is left alone until the
  next join, and staff are told once. It stays stored: only staff call it off.
- **The player's own data says whether they received it.** A waiting restore
  spans two stores, the player's file and the database, and no transaction
  covers both. So the same tick that replaces the items writes a note (which
  order it was) into the player's persistent data and saves the player; only
  then is the order deleted and the restore counted, in one transaction. A
  server that stops before the save still has the order, and carries it out
  after the next join. One that stops after it finds the note, deletes the
  order and gives nothing. There is no moment in which both are open.
- **Hidden players are offline.** To staff who cannot see a vanished player,
  a restore says "when they join" and waits for a real join - doing it at once
  would answer the question of where they are. Lists leave out what was backed
  up since the player came online.
- **In a network a restore belongs to the server the backup is from.**
  Servers have different inventories, items and worlds. Staff can choose
  "on this server" for servers that share one inventory; nothing does that
  on its own.
- **Other modules ask first.** `InventoryBackups#beforeChange` (API) is
  called by whoever is about to empty an inventory - clearing it, staff
  mode - and `PlayerStatus#ownInventory` says whether what a player carries
  is theirs. Neither knows the other module.
- **MEDIUMBLOB on MySQL.** An inventory of full shulker boxes does not fit
  into a `BLOB` (64 KB). Backups above 15 MB are refused, and on MySQL what
  does not fit into the server's own `max_allowed_packet` (4 MB before MySQL 8,
  64 MB since, 16 MB with MariaDB). The server is asked once; what is refused is
  logged as an error that names the setting.
- **A limit in MB next to the limits per cause** (`backups.keep-megabytes`).
  An ordinary backup takes a few KB, so counting them is enough - except for
  the one player with 27 boxes of written books, whose backups would fill the
  disk. The oldest go, whatever their cause, but never the newest or a waiting
  one.
- **Cleaning up in steps.** 250 backups at a time, each step with a connection
  of its own and a pause after it. SQLite has a single connection, and whoever
  joins in that moment needs it.
- **A numbering of its own** for the module's migrations (namespace
  `core:backups`): it takes no number from anybody, and if one fails, only
  the backups are off. It can be repeated after MySQL was cut off in it.

## Consequences

- Staff can undo a wrong restore, and the audit log says who restored what.
- What a plugin does to inventories outside of death, join, quit and world
  change is only covered by the interval - or by the plugin calling
  `InventoryBackups`.
- If the server crashes during a restore for a player who is online, the
  backup may count as restored although the player still has their old
  inventory: the count comes first. Staff see that on the backup and can
  restore it again, after a question. The other way around - given, but not
  counted - cannot happen. The same goes for a single item, with one
  difference: it is saved with the player's next autosave, like anything they
  pick up, so a crash until then takes it back.
- A waiting restore has no such gap (see above), except on servers that share
  one inventory: the note is in the player's file on one of them. That is why
  an order another server had begun is never taken over - it stays visible, and
  once that server is gone, staff can cancel it and decide anew.
- Items put into a chest after the backup exist twice after a restore. No
  plugin can know that; the backup shows time and place for staff to judge.
- An update of Minecraft changes the stored form of items, so every player
  gets one backup more after it.
