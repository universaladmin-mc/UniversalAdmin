# 0030 - Inventory Backups

## Status

Accepted (2.0.0). Uses the audit texts of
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
  staff member saw; a waiting restore belongs to whoever deletes its row.
  Two staff members, or two servers, cannot both win.
- **Replaced in one tick, or not at all.** The current state is stored as a
  backup first. Then everything is replaced in one tick - if the player
  still carries exactly what was stored. If not, it is stored again; after
  five attempts the restore gives up and says so.
- **A restore that cannot happen now waits** in the database, at most one
  per player: offline, on the death screen, in staff mode. After a join it
  waits two seconds, because staff mode (after a crash) and synchronization
  plugins load inventories in the first moments and would overwrite it.
- **In a network a restore belongs to the server the backup is from.**
  Servers have different inventories, items and worlds. Staff can choose
  "on this server" for servers that share one inventory; nothing does that
  on its own.
- **Other modules ask first.** `InventoryBackups#beforeChange` (API) is
  called by whoever is about to empty an inventory - clearing it, staff
  mode - and `PlayerStatus#ownInventory` says whether what a player carries
  is theirs. Neither knows the other module.
- **MEDIUMBLOB on MySQL.** An inventory of full shulker boxes does not fit
  into a `BLOB` (64 KB). Backups above 15 MB are refused with a warning -
  below MySQL's default packet limit of 16 MB.
- **A numbering of its own** for the module's migrations (namespace
  `core:backups`): it takes no number from anybody, and if one fails, only
  the backups are off. It can be repeated after MySQL was cut off in it.

## Consequences

- Staff can undo a wrong restore, and the audit log says who restored what.
- What a plugin does to inventories outside of death, join, quit and world
  change is only covered by the interval - or by the plugin calling
  `InventoryBackups`.
- If the server crashes in the tick of a restore, the player has their old
  inventory back and the backup counts as restored: staff see that and can
  restore it again.
- Items put into a chest after the backup exist twice after a restore. No
  plugin can know that; the backup shows time and place for staff to judge.
- An update of Minecraft changes the stored form of items, so every player
  gets one backup more after it.
