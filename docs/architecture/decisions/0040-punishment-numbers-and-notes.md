# 0040 - A Number for Every Punishment, and Notes on It

## Status

Accepted (2.5).

## Context

"I am banned, why?" in a ticket starts a search: which ban, of which
account, by whom, and what was seen back then? Players could not say which
punishment they meant, and what staff knew about it was in somebody's head
or in another chat.

## Decision

**The number is the id of the row in `punishments`.** Nothing new is stored
and every old punishment has one already.

- It is unique in a network: all servers write into one database.
- It is stable: SQLite (`AUTOINCREMENT`) and MySQL/MariaDB
  (`AUTO_INCREMENT`) never change it, and no code deletes a punishment.
- Imported punishments get one like every other, in the order they are read.
- Numbers may be missing in between; nobody should read a count into them.

**It stands on its own, behind the texts.** Owners who changed a text in
`lang/` keep their text, and the number still appears: it is a text of its
own (`moderation.number`, `moderation.enforcement.number.*`; an empty one
hides it) instead of another `{n}` in the existing ones.

**A number lifts exactly one punishment.** Appeals are about one: a player with
an hour for spam and a permanent ban for cheating must not get rid of the second
by appealing against the first. `/unban` and `/unmute` keep their meaning,
everything of that kind. What stays in force is named in the answer. The input
of the existing actions carries the number (`UnbanInput#number`), so
permissions, guards, the audit log and extensions see the same action as before.

**A banned player learns the number and nothing else that is new.** Who
issued the ban is not on the screen, as before.

**Notes are a table of their own** (`ua_punishment_notes`): number, who, when,
text. They can only be added - by the team, for the team. What was known at
the time of a ban should not change after an appeal. Every note is in the
audit log and passes the [guards](0035-guards-in-the-action-pipeline.md) like
everything else that is done to a player. The person concerned is left out, also
if they are on the team: the notes are about them, not for them. In the audit
log they stay readable, because there nothing is hidden from those who may open
it.

**Notes need `universaladmin.moderation.notes`**, the permission of the staff
notes about a player: it is the same kind of knowledge for the same people.
A second one would have to be handed out on every server before anybody sees
the feature, and forgotten there it would look broken.

**Only `https://` addresses become links**, and only as they stand: the text of
the link is the address. An address with a user name in front of the host
(`https://youtube.com@example.com`) stays plain text. The server never opens
one.

**The proxies read the number from the same row**; the owner's line for the
ban screen is once more in the proxy's own file, because the proxy only reads
the database and does not know the servers' settings.

## Consequences

- `core:moderation` is the first older module with migrations in a namespace
  of its own ([storage.md](../storage.md#migrations)). A migration that fails
  stops its module, and a server without bans is too high a price for a missing
  note. So this one is registered when the module starts instead of when it
  loads; if it fails, only the notes are off, with one line in the log.
- The number tells a player roughly how many punishments there have been.
- Moving to another database type starts again at 1, like everything else
  that is not moved. So does MySQL after a `TRUNCATE`, and the notes of the old
  punishments would be on the new ones; notes that are older than their
  punishment are not shown. Ten minutes are allowed for servers whose clocks
  differ.
- A wrong note stays. The next one corrects it.

## Alternatives

- **A random code per punishment** ("#K7QF2"). Says nothing about the count,
  but needs a column, a second index and codes for all old rows, and is harder
  to read out in a voice call.
- **A number per server.** Two bans of one network would share one.
- **Notes in `punishments.metadata`.** Two staff members writing at the same
  time on two servers would overwrite each other.
- **Storing the chat before a punishment, appeals, cases with several
  punishments.** Each is a feature of its own, with questions about privacy
  and work for the team that a number does not raise.
