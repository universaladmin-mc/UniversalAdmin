# UniversalAdmin WorldGuard

Source and releases: [universaladmin-mc/universaladmin-worldguard](https://github.com/universaladmin-mc/universaladmin-worldguard).

The official extension for [WorldGuard](https://enginehub.org/worldguard):
regions in the admin menu, and an answer to "why can't I build here?".

## Setup

1. Install WorldGuard 7.0.14 or newer in the version for your Paper, with the
   WorldEdit it needs.
2. Put `universaladmin-worldguard-<version>.jar` from the
   [GitHub releases](https://github.com/universaladmin-mc/universaladmin-worldguard/releases) into
   `plugins/` (it needs UniversalAdmin 2.3 or newer).
3. Restart. `/admin modules` lists **WorldGuard**.

Without WorldGuard or WorldEdit the extension disables itself, also when one
of them is switched off while the server runs.

## Profile

**Region** on a player's profile (`/admin` → Players) shows the region they
are in and whether they may build. A click opens the details: every region at
that place by priority, whether the player is owner, member or neither, and
whether they may break and place blocks, open chests, use doors and fight
there. Every answer names the region and the flag behind it:

> Place blocks: no<br>
> Region shop: flag block-place is deny

For players who are offline it is the place where they left. Vanished staff
are offline here, too, for everybody who cannot see them.

The answers are WorldGuard's: the extension asks it what it answers when
somebody really places a block. `worldguard.region.bypass`, which operators
have, is named where it makes the difference.

## Regions

**Regions** in `/admin` lists the worlds, then the regions of a world, with a
search. The page of a region shows its size, corners, priority, parent,
owners, members and flags, and teleports you to a safe place inside. **All
flags** has those that are not set as well, also flags of other plugins. **The
whole world** is WorldGuard's region `__global__`.

Flags, priority, owners and members are changed there with forms, and regions
can be deleted.

- If somebody else has changed a region since you opened it, your change is
  refused and the menu shows how it is now.
- **Deleting** asks first and says how many regions inherit from this one.
  They stay, without what they had from it. There is no undo, but the audit
  log keeps shape, corners, priority, parent, owners, members, flags and the
  regions that inherited from it - of a list with more than 10,000 characters
  only the beginning. `__global__` cannot be deleted.
- **`__global__`:** a flag there counts for the whole world, so the menu asks
  again. The first owner or member of it protects the whole world against
  everybody else. Without the last one everybody may build again where no
  region and no flag says otherwise. The menu warns about both.

## Commands

| Command | What it does |
|---|---|
| `/admin region` | Opens the menu; the console gets the number of regions in each world |
| `/admin region here [player]` | Which regions are there, and who may do what and why |
| `/admin region <region> [world]` | Opens the region; the console gets it as text |
| `/admin region tp <region> [world]` | Teleports you into it |

`/admin regions` does the same. Without a world, yours is searched first, then
all others. `/rg` stays WorldGuard's own command.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.worldguard.view` | op | See regions, who may do what in them, and where any player is or left the server |
| `universaladmin.worldguard.teleport` | op | Teleport into a region |
| `universaladmin.worldguard.members` | op | Add and remove owners and members |
| `universaladmin.worldguard.flags` | op | Set and remove flags |
| `universaladmin.worldguard.priority` | op | Change the priority |
| `universaladmin.worldguard.delete` | op | Delete regions |

With UniversalAdmin 2.6 or newer the [staff ranks](../user/team.md#in-the-extensions)
bring them along: helpers see regions, moderators teleport to them, admins change
members and priority and delete regions, and only owners set flags. After an
update that is so once you [say so](../user/team.md#give-more-or-less).

Every change needs the first one, too. They are not WorldGuard's own
permissions: whoever has `universaladmin.worldguard.flags` may set every flag
of every region, whatever `worldguard.region.flag.*` says. Give it only to
people you trust like an operator - other plugins can add flags that run
commands from the console.

There are no settings.

## Limits

- Regions cannot be created or moved here, and what they inherit from cannot be
  changed. That needs a selection and a look at the place: WorldEdit's wand with
  `/rg define` and `/rg redefine` is the better tool.
- Other plugins that forbid something on their own are not seen, and neither
  are WorldGuard settings outside of regions, such as its block blacklist.
- Whether the groups of an offline player are known depends on the permission
  plugin - with Vault they usually are. If they are not and a region belongs to
  a group, the answers are for the player's name alone, and the page says so.
- The flags `teleport` and `spawn` need you to be in the region's world.
- WorldGuard writes changes to its files on its own, within half a minute and
  when the server stops. If it cannot, the list of worlds says so.

Every change has an entry in the audit log, with the value before and after.
