# 0045 - Staff Ranks Bring the Permissions of the Official Extensions

## Status

Accepted (2.6.0).

## Context

The [staff ranks](0036-staff-ranks.md) only knew UniversalAdmin's own
permissions. Whoever gave their team ranks and then installed CoreProtect,
WorldGuard or Voice Chat for it found that nobody could use them: every
permission of an extension is for operators, and the owner had to look up the
nodes in the documentation of each one. With eight official extensions that is
the rule and not the exception any more.

## Decision

- **The lists of the ranks contain the permissions of the official extensions**,
  like any other. They belong to the ranks from `ranks.rights-version: "2.6"` on,
  so an update alone still gives nobody anything.
- **Whether the extension is installed makes no difference to the lists.** A
  child permission nobody asks for does nothing. The other way, adding rights
  when an extension starts, would depend on the order plugins start in and on
  permission plugins noticing that a permission changed.
- **It is only told where the extension is.** `/admin ranks`, its page and
  "Staff & rights" name an extension if its permission is registered on the
  server (`ExtensionRights`), and the hint that the ranks lack something ignores
  what belongs to an extension that is not there.
- **Who gets what follows the rest of the ranks:** helpers and moderators look,
  admins change what can be put right again, for one player or one region.
  Left to the owner is what gives more than it seems to or is easily abused:
  - changing money: the ranks protect players from staff, not an economy from
    somebody who gives it away,
  - a rollback without a player's name, which changes what everybody built,
  - WorldGuard's flags, because other plugins add flags that run console
    commands. That would be `schedule.commands` by another way,
  - reloading MiniMOTD and Discord, as with `/admin reload`.
- **Extensions by others are in no rank.** UniversalAdmin cannot know what
  their permissions do.

## Consequences

- A new permission of an official extension needs a new version of
  UniversalAdmin before a rank has it. Until then it is for operators, as
  before. A test compares the lists with the permission tables in
  `docs/extensions/`.
- Whoever has set the version to 2.6 and installs an extension a year later
  gives the team its permissions with that. This is on purpose, and the
  documentation of each extension says it.
- With the Vault extension everybody who can open a player's profile sees the
  balance, helpers included: the extension makes that a part of
  `universaladmin.players.view`. `vault.view` is in the ranks from admin on all
  the same, for the day the extension does not do that any more.

## Alternatives

- **Every extension says itself which rank gets its permissions**, through the
  API. That is the better place for the knowledge, but an update of an extension
  would then change what a rank may do, unless every extension kept a version of
  its rights as well. Servers would have one setting for each.
- **Granting the permissions only while the extension runs.** See above.
