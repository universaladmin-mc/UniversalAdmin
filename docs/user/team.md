# Setting up your team

Your team has four ranks: **helper**, **moderator**, **admin** and **owner**.
A rank is one permission. It brings the usual rights along, and nobody can act
against somebody with a higher or the same rank.

## Give somebody a rank

A rank is given where your permissions live - in your permission plugin, not
in the game. These are the commands for LuckPerms. `/admin` →
**Staff & rights** says the same in the game and puts the command for a role into
the chat.

**1. Give yourself `uarank.owner` first**, or the group you as the owner are in:

```
/lp user YourName permission set uarank.owner
```

Do this even if you are an operator or have every permission. Groups inherit
the ranks of the groups below them: if your owner group inherits the admin
group, you count as an admin as soon as that one has a rank - and other admins
could not be stopped by you any more. And without a rank of your own, whoever
gets the first one stands above you, unless you are an operator.

**2. Then your team.** One line makes Mia a moderator:

```
/lp user Mia permission set uarank.moderator
```

If you have groups (or want a prefix in the chat), give the rank to the group:

```
/lp creategroup moderator
/lp group moderator permission set uarank.moderator
/lp user Mia parent add moderator
```

That is all. It counts right away, Mia does not have to rejoin. If you take a
rank away, that takes up to ten seconds.

| Rank | Permission | May, on top of what the lower ranks may |
|---|---|---|
| Helper | `uarank.helper` | Answer reports, warn, mute, kick, freeze, vanish, staff chat and notes, teleport to players, bring them and send them to somebody |
| Moderator | `uarank.moderator` | Ban (also by address) and unban, punishment templates, staff mode, look into inventories and their backups, lock and clear the chat, read the audit log, add to the whitelist, move players in a network, see the schedule |
| Admin | `uarank.admin` | Heal, gamemode, effects and everything else on the player page, edit inventories, restore backups, broadcasts, maintenance, restart, worlds, whole whitelist, performance, nicks, see IP addresses and `/admin ranks`, plan tasks in the [schedule](modules/schedule.md) |
| Owner | `uarank.owner` | Settings, `/admin reload` and `/admin update`, shut the server down, maintenance and whitelist of the whole network, import punishments, planned console commands and tasks on other servers |

Every permission of each rank is listed [below](#every-permission-of-each-rank).

`/admin ranks` tells you when something looks wrong: nobody is known as owner,
or an operator counts as less than an owner because of a rank.

## Who can act against whom

- **A higher rank can act against a lower one.** Helper, moderator, admin,
  operator, owner - in this order.
- **The same rank cannot.** Two moderators cannot ban each other. They can lift
  each other's punishments, though.
- **Players without a rank are not protected.** Everybody with the permission
  can act against them.
- **An operator is protected from everybody but operators and owners**, without
  having a rank - on a new server. On a server that was there before version 2.3
  you [switch that on](#protect-operators). Operators among themselves can do
  everything, as before.
- **A rank counts more than being an operator.** An operator with
  `uarank.moderator` is a moderator, also if they are an operator on another
  server of your network. The highest rank counts.
- **The console can do everything.** If a rank is ever in your way, use the
  console.

This is about everything that is done to a player: punishments, notes,
clearing or editing an inventory, gamemode, nickname, sending them to another
server and so on - in menus, commands, templates and from Discord. In menus,
what you cannot do is grey and says why ("Steve has a higher rank than you").
It is not about looking: a helper can open the profile and the history of an
admin.

It counts **while they are offline**, too. UniversalAdmin remembers who has
which rank, also after a restart.

### Lifting punishments

What a higher rank has decided stays: a moderator cannot lift a ban, mute,
freeze or warning that came from an admin. This is about the rank the admin
has today, not about the one they had back then. Punishments from the
console, from Discord and imported ones can be lifted by everybody with the
permission.

The same goes for staff notes: a helper cannot delete what an admin wrote, no
matter whom it is about. The text of a deleted note stays in the audit log.
Notes about themselves are kept from everybody but owners and operators, see
[Staff notes](modules/moderation.md#staff-notes).

### IP bans

An IP ban locks out everybody who plays from that address. If one of them has
a higher rank, or the same one, it is refused - ban the account by name
instead. UniversalAdmin looks at who is online on this server right now, and
with [alt detection](modules/moderation.md#alt-detection) switched on also at
the accounts that played from there lately.

In a network without alt detection, an IP ban can therefore hit somebody of a
higher rank who plays from the same address on another server. The console can
lift it.

## Who has which rank

`/admin ranks` lists everybody with a rank and every operator: since when it
is known, where it comes from, and when it was last confirmed. The same is in
the menu, with the commands to give a rank: under `/admin` → **Staff & rights** →
**Who has which rank?**, or **Ranks** for whoever does not see the first.

Permission plugins only tell about players who are online. So:

- **A rank you give to somebody who is offline** protects them from their next
  join on.
- **A rank you take away while they are offline** cannot be noticed until they
  are back. Until then they are listed and protected. `/admin ranks forget Mia`
  (or a click in the menu) removes them right away; whoever still has the rank
  is back on the list when they join.
- **In a network** the same command removes what other servers still have
  written down, if somebody has a lower rank now and was not on those servers
  since. The rank they have on this server stays.

Both also say whether operators are protected.

## Give more, or less

A rank is a starting point. Everything else is up to the
[permissions](permissions.md):

```
/lp group helper permission set universaladmin.moderation.tempban
/lp group moderator permission set universaladmin.moderation.ipban false
```

**An update never gives a rank more rights by itself.** When a new version
brings something new, your ranks keep the permissions they had, and
`/admin ranks` says so. If you want them to have the new ones as well, enter
the version in `plugins/UniversalAdmin/config.yml` and restart the server:

```yaml
ranks:
  rights-version: "2.6"
```

A server that starts with version 2.6 has it like that already. What came later
than 2.3, and who gets it:

| Since | Moderator | Admin | Owner |
|---|---|---|---|
| 2.4: [schedule](modules/schedule.md) | sees the tasks | creates, changes, runs, skips and postpones them - only what they may do by hand as well, so a restart, but no shutdown | also console commands (they stay off until `schedule.console-commands` is on), and tasks on other servers of a network |
| 2.5: [the fullest places](modules/performance.md) | - | teleports to the places with the most entities | - |
| 2.5: [doctor](doctor.md) | - | sees what is wrong with the server and can write the report file | the same |
| 2.6: the official extensions | see [In the extensions](#in-the-extensions) | | |

### In the extensions

The ranks have the permissions of the official extensions, too. Each rank may
do what the ranks before it may, and:

| Extension | Helper | Moderator | Admin | Owner |
|---|---|---|---|---|
| [CoreProtect](../extensions/coreprotect.md) | sees who broke and placed what | also sees what was taken out of containers, teleports there | rolls back and restores what one player did | the same for everybody in an area at once |
| [WorldGuard](../extensions/worldguard.md) | sees regions, who may do what in them, and in which one a player is or left | teleports to regions | changes members and priority, deletes regions | sets flags - other plugins add some that run console commands |
| [Vault](../extensions/vault.md) | sees balances, as part of the player profile | - | - | gives, takes and sets money |
| [Voice Chat](../extensions/voicechat.md) | joins the staff voice group | sees the voice status on profiles, takes players out of a group | - | - |
| [MiniMOTD](../extensions/minimotd.md) | - | - | sees and changes the text shown during maintenance | reloads its files |
| [Discord](../extensions/discord.md) | - | - | - | `/admin discord` |

- **You do not have to do anything when you install one later.** The
  permissions wait in the ranks and do nothing until then. `/admin ranks` and
  **Staff & rights** only name extensions that are on the server.
- **Balances are part of the player profile**: with the Vault extension everybody
  who can open one sees them, so helpers and moderators do as well. To hide them,
  set `universaladmin.vault.view` to `false` for those.
- **To take something away again**, for example the lookups from your helpers:
  `/lp group helper permission set universaladmin.coreprotect.lookup false`

**`universaladmin.*`** gives every permission, but no rank. Whoever has only
that is not protected, and cannot act against anybody with a rank - not even a
helper. Give yourself `uarank.owner` as well, and your admins `uarank.admin`.

**`universaladmin.players.teleport`** is one permission for all of it: go to
somebody, bring them here, send them to somebody else. A helper has it. If they
should not, take it away:
`/lp group helper permission set universaladmin.players.teleport false`

**A rank in one world only** (`/lp user Mia permission set uarank.helper true
world=nether`) comes and goes with the world she is in. What was seen last
counts while she is offline. Better give ranks everywhere.

**`*`** (every permission there is) counts like an operator. If somebody has a
rank as well, the rank counts.

## Networks

Give the rank to the group as always; LuckPerms shares it between the servers
if they use the same database. If somebody has different ranks on different
servers, the highest one protects them everywhere, because a ban counts
everywhere. What they can do themselves depends on the server they are on.
Update all servers: an older version does not know the ranks and lets everybody
act against everybody.

An operator of one server is protected on the others, too, as soon as their
server runs this version. Every server has its own `config.yml`, so
[switch the protection on](#protect-operators) on each of them.

## Discord

Members who act through the [Discord bot](../extensions/discord.md) count as
helpers: they can act against players, not against your team. A role can have a
higher rank - list the rank with the other permissions of that role:

```yaml
bot:
  roles:
    "123456789012345678":
      - "uarank.moderator"
      - "universaladmin.moderation.*"
```

On Discord a rank does not bring its rights along, so list both - and use
`universaladmin.*` for everything: next to `*` a rank is not recognised.

## Show the rank in the tab list or the chat

With PlaceholderAPI and the [Placeholders extension](../extensions/placeholderapi.md)
(UniversalAdmin 2.4, Placeholders 2.1): `%universaladmin_rank%` is `Moderator`,
`%universaladmin_rank_id%` is `moderator`. Both are empty for staff who play
under a nick, so the rank does not give them away.

## If you update from an older version

- **Nothing changes by itself.** Nobody has a rank until you give one, nobody
  has more or fewer permissions than before, and everybody can act against the
  same players as before.
- **Operators are not protected yet**, unless they have a rank. We recommend
  that you [switch it on](#protect-operators).
- **The ranks have the permissions of 2.3** until you
  [raise that](#give-more-or-less): no rank brings the schedule or the
  permissions of the extensions along.
- The long permission lists from earlier versions of these docs still work.
  Give the group its rank, and you can remove them.

## Protect operators

With this protection, somebody who is not an operator can no longer ban, kick,
freeze ... an operator. Whoever has the permission `*` counts as one.

It is **on for a new server** and **off after an update** from a version before
2.3. Not every owner is an operator: with `universaladmin.*` alone you could
otherwise not stop an operator who goes rogue any more, and an update you did
not even notice would have done that.

To switch it on:

1. If you are not an operator, give yourself the highest rank first:
   `/lp user YourName permission set uarank.owner`
2. Set this in `plugins/UniversalAdmin/config.yml`:

   ```yaml
   ranks:
     protect-operators: true
   ```

3. Run `/admin reload`. `/admin ranks` now says that operators are protected.

`false` switches it off again. It can only be changed in the file, so that
nobody switches it off in a menu. For the same reason
`/admin settings get ranks.protect-operators` does not show the value;
`/admin ranks` does.

## If a rank does not work

- **They have the rank in `/admin ranks`, but not the permissions:** LuckPerms
  has to read the permissions that belong to a permission. It does, unless
  `apply-bukkit-child-permissions` is `false` in its `config.yml`.
- **They are not in `/admin ranks`:** the list shows who has been online since
  they got the rank. Check with `/lp user Mia permission check uarank.moderator`.
- **You are the owner, but count as an admin:** your group inherits the rank of
  the admin group. Give yourself or your group `uarank.owner`.
- **"The staff ranks are not running":** the part of UniversalAdmin that looks
  after them could not start. Nobody is protected until that is fixed, and the
  ranks bring no permissions. The console has the reason; restart afterwards.
- **"The staff ranks are still being read":** the server has just started and
  the database has not answered yet. Try again in a moment.

## Every permission of each rank

Each rank has the permissions of the ranks above it in this list, too. The ones
of the schedule are there since 2.4, `universaladmin.performance.teleport` and
`universaladmin.doctor` since 2.5, the ones of the extensions since 2.6 -
[after an update](#give-more-or-less) once you say so.

**Helper**

```
universaladmin.menu.open
universaladmin.reports.view
universaladmin.reports.manage
universaladmin.chat.staff
universaladmin.chat.protection.notify
universaladmin.chat.protection.violations
universaladmin.moderation.use
universaladmin.moderation.view
universaladmin.moderation.notify
universaladmin.moderation.notes
universaladmin.moderation.kick
universaladmin.moderation.warn
universaladmin.moderation.mute
universaladmin.moderation.tempmute
universaladmin.moderation.unmute
universaladmin.moderation.freeze
universaladmin.moderation.unfreeze
universaladmin.moderation.vanish
universaladmin.bypass.vanish
universaladmin.players.view
universaladmin.players.teleport
universaladmin.network.view
universaladmin.network.goto
universaladmin.coreprotect.lookup
universaladmin.worldguard.view
universaladmin.voicechat.staffgroup
```

**Moderator**

```
universaladmin.moderation.ban
universaladmin.moderation.tempban
universaladmin.moderation.ipban
universaladmin.moderation.unban
universaladmin.moderation.removewarn
universaladmin.moderation.punish
universaladmin.moderation.alts
universaladmin.moderation.staffmode
universaladmin.moderation.staffmode.recover
universaladmin.moderation.godmode
universaladmin.moderation.collision
universaladmin.reports.bypass-limits
universaladmin.chat.manage
universaladmin.chat.bypass
universaladmin.chat.protection.view
universaladmin.nick.see
universaladmin.players.inventory.view
universaladmin.players.enderchest.view
universaladmin.backups.view
universaladmin.backups.create
universaladmin.backups.teleport
universaladmin.audit.view
universaladmin.whitelist.view
universaladmin.whitelist.add
universaladmin.network.send
universaladmin.schedule.view
universaladmin.coreprotect.containers
universaladmin.coreprotect.teleport
universaladmin.worldguard.teleport
universaladmin.voicechat.manage
```

**Admin**

```
universaladmin.status
universaladmin.update.notify
universaladmin.ranks.view
universaladmin.ranks.forget
universaladmin.moderation.alts.forget
universaladmin.bypass.alt-check
universaladmin.chat.protection.manage
universaladmin.nick.use
universaladmin.nick.others
universaladmin.players.ip
universaladmin.players.heal
universaladmin.players.feed
universaladmin.players.extinguish
universaladmin.players.effects.add
universaladmin.players.effects.remove
universaladmin.players.effects.clear
universaladmin.players.set.health
universaladmin.players.set.food
universaladmin.players.set.xp
universaladmin.players.set.level
universaladmin.players.fly.toggle
universaladmin.players.fly.speed
universaladmin.players.walk-speed
universaladmin.players.glow
universaladmin.players.gravity
universaladmin.players.collision
universaladmin.players.gamemode
universaladmin.players.inventory.edit
universaladmin.players.enderchest.edit
universaladmin.backups.restore
universaladmin.backups.take
universaladmin.server.view
universaladmin.server.broadcast
universaladmin.server.maintenance
universaladmin.bypass.maintenance
universaladmin.server.restart
universaladmin.worlds.view
universaladmin.worlds.view.seed
universaladmin.worlds.teleport
universaladmin.worlds.spawn.set
universaladmin.worlds.time.set
universaladmin.worlds.weather.set
universaladmin.worlds.difficulty.set
universaladmin.worlds.border.manage
universaladmin.worlds.gamerule.manage
universaladmin.whitelist.remove
universaladmin.whitelist.toggle
universaladmin.whitelist.temporary
universaladmin.bypass.network-whitelist
universaladmin.performance.view
universaladmin.performance.entity-clear
universaladmin.performance.teleport
universaladmin.audit.details
universaladmin.network.alert
universaladmin.schedule.manage
universaladmin.doctor
universaladmin.coreprotect.rollback
universaladmin.worldguard.members
universaladmin.worldguard.priority
universaladmin.worldguard.delete
universaladmin.minimotd.view
universaladmin.minimotd.maintenance
universaladmin.minimotd.texts
universaladmin.minimotd.end
universaladmin.vault.view
```

**Owner**

```
universaladmin.settings.manage
universaladmin.reload
universaladmin.update.apply
universaladmin.server.shutdown
universaladmin.server.maintenance.network
universaladmin.whitelist.network
universaladmin.moderation.import
universaladmin.schedule.commands
universaladmin.schedule.network
universaladmin.coreprotect.rollback.everybody
universaladmin.worldguard.flags
universaladmin.vault.give
universaladmin.vault.take
universaladmin.vault.set
universaladmin.minimotd.reload
universaladmin.discord.manage
```

Not in any rank: `universaladmin.reports.create`, because everybody has it,
and the permissions of extensions by others.
