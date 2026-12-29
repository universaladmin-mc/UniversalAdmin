# Setting up your team

Your team has four ranks: **helper**, **moderator**, **admin** and **owner**.
A rank is one permission. It brings the usual rights along, and nobody can act
against somebody with a higher or the same rank.

## Give somebody a rank

A rank is given where your permissions live - in your permission plugin, not
in the game. With LuckPerms, one line makes Mia a moderator:

```
/lp user Mia permission set uarank.moderator
```

If you have groups (or want a prefix in the chat), give the rank to the group:

```
/lp creategroup moderator
/lp group moderator permission set uarank.moderator
/lp user Mia parent add moderator
```

That is all. It counts right away, Mia does not have to rejoin.

| Rank | Permission | May, on top of what the lower ranks may |
|---|---|---|
| Helper | `uarank.helper` | Answer reports, warn, mute, kick, freeze, vanish, staff chat and notes, teleport to players |
| Moderator | `uarank.moderator` | Ban (also by address) and unban, punishment templates, staff mode, look into inventories and their backups, lock and clear the chat, read the audit log, add to the whitelist, move players in a network |
| Admin | `uarank.admin` | Heal, gamemode, effects and everything else on the player page, edit inventories, restore backups, broadcasts, maintenance, restart, worlds, whole whitelist, performance, nicks, see IP addresses and `/admin ranks` |
| Owner | `uarank.owner` | Settings, `/admin reload` and `/admin update`, shut the server down, maintenance and whitelist of the whole network, import punishments |

Every permission of each rank is listed [below](#every-permission-of-each-rank).

**You yourself** need nothing if you are an operator and your server started
with version 2.3 or later. On an older server
[switch the protection of operators on](#protect-operators), or give yourself
`uarank.owner`. That also puts you above other operators.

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
  everything, as before. If an operator has a rank, the rank counts.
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

### IP bans

An IP ban locks out everybody who plays from that address. If one of them has
a higher rank, or the same one, it is refused - ban the account by name
instead. UniversalAdmin looks at who is online on this server right now, and
with [alt detection](modules/moderation.md#alt-detection) switched on also at
the accounts that played from there lately.

## Who has which rank

`/admin ranks` lists everybody with a rank and every operator: since when it
is known, where it comes from, and when it was last confirmed. The same is in
the menu under `/admin` → **Ranks**, with the commands to give a rank.

A rank that is taken away while somebody is offline cannot be noticed until
they are back - permission plugins only tell about players who are online. Until
then they are listed and protected. `/admin ranks forget Mia` (or a click in
the menu) removes them right away; whoever still has the rank is back on the
list when they join.

Both also say whether operators are protected.

## Give more, or less

A rank is a starting point. Everything else is up to the
[permissions](permissions.md):

```
/lp group helper permission set universaladmin.moderation.tempban
/lp group moderator permission set universaladmin.moderation.ipban false
```

The rights of a rank stay as they are. When an update brings something new, it
comes with its own permission and no rank gets it by itself - you decide.

**`universaladmin.*`** gives every permission, but no rank. Whoever has only
that is not protected from the others; give them `uarank.admin` as well.

**`*`** (every permission there is) counts like an operator. If somebody has a
rank as well, the rank counts.

## Networks

Give the rank to the group as always; LuckPerms shares it between the servers
if they use the same database. If somebody has different ranks on different
servers, the highest one protects them everywhere, because a ban counts
everywhere. What they can do themselves depends on the server they are on.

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

## If you update from an older version

- **Nothing changes by itself.** Nobody has a rank until you give one, nobody
  has more or fewer permissions than before, and everybody can act against the
  same players as before.
- **Operators are not protected yet**, unless they have a rank. We recommend
  that you [switch it on](#protect-operators).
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
nobody switches it off in a menu.

## If a rank does not work

- **They have the rank in `/admin ranks`, but not the permissions:** LuckPerms
  has to read the permissions that belong to a permission. It does, unless
  `apply-bukkit-child-permissions` is `false` in its `config.yml`.
- **They are not in `/admin ranks`:** the list shows who has been online since
  they got the rank. Check with `/lp user Mia permission check uarank.moderator`.
- **"The staff ranks are still being read":** the server has just started and
  the database has not answered yet. Try again in a moment.

## Every permission of each rank

Each rank has the permissions of the ranks above it in this list, too.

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
universaladmin.audit.details
universaladmin.network.alert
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
```

Not in any rank: `universaladmin.reports.create`, because everybody has it, and
the permissions of extensions such as `universaladmin.discord.manage`.
