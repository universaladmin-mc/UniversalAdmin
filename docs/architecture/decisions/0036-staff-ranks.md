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
- **An update gives no rank a right.** Servers install updates on their own. If
  a rank got the permission of every new feature, an update would hand out rights
  the owner has not seen. A test fails when a permission is in no rank and not on
  the list of those left out.
- **The owner says from which version the rights are** (2.4,
  `ranks.rights-version`). Without that, every new feature would be missing in
  the ranks for good, also on a server that starts today, and the ranks would be
  worth less with each version. Every right added since 2.3 is listed with its
  version; a new server begins with the newest, an existing `config.yml` gets
  "2.3" and keeps what it has through later updates (`ConfigCompletion`, as for
  the operators below). The console says it once, `/admin ranks` and the menu
  page as long as something is missing. A value nobody can read counts as 2.3.
- **The official extensions** belong to it since 2.6, see
  [ADR 0045](0045-staff-ranks-and-extensions.md).
- **The order** is helper, moderator, admin, operator, owner. The owner is above
  operators, or giving oneself the highest rank would mean to be below one's own
  operators.
- **An explicit rank counts more than being an operator or having `*`**,
  wherever either was seen, or an operator could never be put below another.
  That is one rule in one place (`Standing#WEIGHT`), for one server and for
  several: of all that is known the highest rank counts, and only without any
  rank being an operator does. Comparing the levels alone would let an admin
  who is an operator on another server lose the rank to that - and with
  operators unprotected, all of the protection.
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
  early at the quit. That goes for everybody something is done to, online or
  not; whoever does it has what they have right now. Operators are read from the
  server, not from the table.
- **Who lost the rank while offline stays listed** until they join or somebody
  removes them (`/admin ranks forget`). Protecting somebody too long is the
  better mistake. In a network the same removes only the records of the other
  servers if they count more than the rank here, which is then the newer one.
- **A rank this version does not know counts as owner**, with a warning. It was
  written by a newer version, on a server that was downgraded or in a network
  that is updated server by server. To skip it would protect nobody who has it.
- **Until the table is read, nobody offline is acted against.** It takes a
  moment after the start; guessing would be wrong exactly then.
- **Lifting asks about the issuer's rank of today.** It is refused only if the
  issuer is higher and at least one of the two has a rank, so that nothing
  changes on a server without ranks. The same rank may lift: that is how a
  colleague's mistake is corrected. Deleting a note asks about its author the
  same way, and the audit log keeps the text.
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
  refusal shows staff below them that this is no ordinary player. It names
  neither the nick nor who it is, so that typing one does not tell the other.
  Only lifting a punishment names the issuer, with the name the history shows.
- An owner whose group inherits the admin group counts as an admin until they
  are given `uarank.owner`: Bukkit does not tell which of two permissions was
  meant. The docs, `/admin ranks` and the menu page start with that step, and
  both say it when it looks as if it was forgotten.
- If the module cannot start, nobody is protected. Refusing everything instead
  would take away moderation because of a broken table. The log and
  `/admin ranks` say it.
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
