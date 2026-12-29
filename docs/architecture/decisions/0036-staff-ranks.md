# 0036 - Staff Ranks

## Status

Accepted (2.3.0).

## Context

Every permission said what somebody may do, never to whom. On a default
installation a helper with the documented template could ban the owner, and a
moderator could lift the ban an admin had just issued. The documented way to
set up a moderator was a list of permissions to copy.

[ADR 0035](0035-guards-in-the-action-pipeline.md) made the action pipeline ask
who may act against whom. This is the first answer that comes with the plugin.

## Decision

- **Four ranks, each one permission** (`uarank.helper`, `.moderator`,
  `.admin`, `.owner`) with its usual rights as Bukkit child permissions, so that
  every permission plugin can give them. Not configurable: neither the number
  nor the names.
- **Outside of `universaladmin.*`.** The docs recommended that wildcard for
  admins; with the ranks in it everybody who has it would have become an owner.
  A wildcard over everything (`*`, `uarank.*`) is recognised by a permission
  nobody is ever given, `uarank.every-permission`, and counts as an operator.
  Whether a rank was given next to it shows in the list of permissions the
  player was given by name.
- **The rights are closed.** Servers install updates on their own. If a rank got
  the permission of every new feature, an update would hand out rights the owner
  has not seen. A test fails when a permission is in no rank and not on the list
  of those left out.
- **The order** is helper, moderator, admin, operator, owner. An explicit rank
  counts more than being an operator, or an operator could never be put below
  another. The owner is above operators, or giving oneself the highest rank would
  mean to be below one's own operators.
- **The same rank refuses each other; operators without a rank do not.** The
  first is what people expect from ranks. The second is how it was, and nobody
  on such a server has asked for anything else.
- **Operators are protected on a new server, not after an update**
  (`ranks.protect-operators`). Updates install themselves and never change by
  themselves what people can do. This one would have: an owner with
  `universaladmin.*` and without OP could no longer have banned an operator,
  and would have found out when one goes rogue. So an existing `config.yml`
  gets the option switched off (`ConfigCompletion.UPDATE_VALUES`), in memory
  from the first start on, whether or not the file can be written. The console
  says it once, `/admin ranks` and the menu page always. It is recommended for
  those servers, too; an owner without OP takes `uarank.owner` first. The
  setting is only read from the file, because a staff member who may change
  settings could switch it off otherwise.
- **The last known rank is stored** (`ua_staff_ranks`) and kept in memory. No
  permission plugin can be asked about an offline player through Bukkit. A rank
  counts from the moment it is seen; losing one counts when it is seen twice,
  five seconds apart, because some permission plugins are late at the join and
  early at the quit. Operators are read from the server, not from the table.
- **Who lost the rank while offline stays listed** until they join or somebody
  removes them (`/admin ranks forget`). Protecting somebody too long is the
  better mistake.
- **Until the table is read, nobody offline is acted against.** It takes a
  moment after the start; guessing would be wrong exactly then.
- **Lifting asks about the issuer's rank of today.** It is refused only if the
  issuer is higher and at least one of the two has a rank, so that nothing
  changes on a server without ranks. The same rank may lift: that is how a
  colleague's mistake is corrected.
- **Discord counts as a helper.** Its actors have no player and `*` in the bot's
  config means "every command", not "the owner". A role can be given a rank.
- **In a network the highest rank of all servers counts for the target**, since
  punishments apply everywhere, and the rank on this server for whoever acts.

## Consequences

- An admin group with `universaladmin.*` has no rank. It loses nothing with an
  update, and it is not protected until it is given one. Where operators are
  protected, it cannot act against them.
- An updated server on which nobody reads the console or opens the ranks keeps
  the gap: a moderator can ban an operator who has no rank.
- `SettingsService#reset` writes the default into the file instead of removing
  the line. A missing line would come back with the value for an update.
- An IP ban on one server of a network does not know who plays from the address
  on another one, unless alt detection is on.
- Issuing a second, milder punishment does not weaken the first: both stay in
  force, so this is no way around the rule for lifting.
- Somebody of a higher rank who plays under a nick is still protected, and the
  refusal shows staff below them that this is no ordinary player. It names the
  nick, not who it is.
- The ranks have no switch. Whoever does not want them does not give them.

## Alternatives

- **Reading the group weights of LuckPerms.** Precise, but a dependency, and
  nothing for the other permission plugins.
- **Ranks assigned in the game, stored by UniversalAdmin.** A second permission
  system next to the one the server already has, and one more thing that can
  give rights.
- **A configurable list of ranks.** Four fit nearly every team, and ranks of
  one's own can still be built with permissions and an `ActionGuard`.
- **Operators protected everywhere from the start**, with the option to switch
  it off. It closes the gap on every server, but at the price above.
- **Equal ranks may act against each other.** Then a moderator could ban
  another, which is the case ranks are asked for.
- **Snapshot of the issuer's rank on every punishment.** The ban of a moderator
  who was removed for abuse would keep its protection.
