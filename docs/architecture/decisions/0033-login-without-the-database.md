# 0033 - A Login the Database Gives No Answer For

## Status

Accepted (2.0.0).

## Context

Whether a player may join is decided by questions to the database: is this
account or address banned, is the temporary whitelist entry still valid. The
listeners for `AsyncPlayerPreLoginEvent` waited for the answer without a limit
and without a plan for no answer. Bukkit logs an exception from a listener and
goes on, so nobody had decided what happens - the way it failed did:

- **A quick error** - the SQLite file locked by a backup tool, a full disk, a
  dropped connection - ended the listener, and the login stayed allowed.
  Banned players got in.
- **An unreachable database** made every question wait 30 seconds, the
  default of the connection pool. Minecraft gives up on a login after 30
  seconds, so nobody got in, and the player read "took too long to log in".

## Decision

- **One setting decides:** `database.when-login-check-fails`, `refuse`
  (default) or `allow`. It applies to every check that decides who may join.
  It belongs to the database section and not to a module, because Moderation
  and Whitelist share it. `/admin reload` applies it.
- **One place applies it:** `login.LoginGuard`. It waits 5 seconds at most -
  as long as the proxy plugins wait for a connection. After a wait in vain,
  the next questions within 10 seconds only get half a second: one login asks
  up to six times, and six full waits would end in Minecraft's own timeout
  again. Every login check waits through it, never with `join()`.
- **A refused player reads that it is not about them** and that they should
  try again in a moment (`login.unchecked`, translated).
- **The log gets one line per login** with the reason the database gave and
  the name of the setting, not a stack trace.
- **The mutes are loaded with it.** Chat used to ask the database for every
  message and to fail open the same way. Now the login loads the player's
  mutes into memory, as it already did for a freeze, and chat, signs, books
  and commands are checked there. They follow the actions that issue and lift
  mutes, the messages of other servers, and a reload once a minute. Only for
  a player whose mutes are not loaded (let in by `allow`, or online while the
  plugin starts) does a chat message ask the database, with the same wait and
  the same rule: `refuse` holds the message back and tells the player.
- **What does not decide who may join never refuses:** a nick, the vanish
  state or alt detection that cannot be loaded is a line in the log. These
  are asked after the deciding checks, so not at all for a refused login.

### Why refuse is the default

The setting matters most on a small public server: the owner is asleep, and
nobody watches the log.

- A hiccup is the common case. With `refuse` it costs one player one more
  click on "join"; with `allow` it can cost a griefed spawn. Waiting can be
  made up for, damage often cannot.
- In a long outage nothing else protects the server either: no ban, mute or
  freeze holds, and staff cannot punish anyone, since that is written to the
  same database. "Open" then means open for exactly the people who were
  thrown out.
- For an unreachable database, nobody got in before either. New is only that
  it is quick and explained.

The price: while the database is down, the server is closed, for its owner
too. Players who are online stay online, the console works, and one line in
`config.yml` plus `/admin reload` opens it. A server among friends without a
ban list loses nothing with `allow`.

### The proxy plugins

`ban-check.allow-on-error` keeps its default `true`: the proxy passes the
player on, and the server they arrive at decides by its own setting. With
`refuse` there as the default, a banned player still reaches no server with
UniversalAdmin. One place decides, and an outage does not close servers that do
not need UniversalAdmin. Servers *without* UniversalAdmin let everyone in, so a
network that has some and wants to be strict sets `false`. The screen for that
case is now a text in the proxy's `config.yml` like all others
(`messages.check-unavailable`).

## Consequences

- A database that needs longer than 5 seconds per question makes logins fail.
  Before, they were let through late; now the log says what is slow.
- A mute somebody writes into the database by hand counts after a minute at
  most, no longer with the next message.
- `allow` is not "check later": a banned player let in during an outage stays
  until staff kicks them or they leave.
- An unreachable database at *startup* is unchanged: the plugin does not
  start ([storage.md](../storage.md#health)), and then checks nothing.

## Alternatives

- **Only a shorter timeout.** Makes "banned players get in" the reliable
  outcome instead of the occasional one.
- **`allow` as the default, like the proxy.** Friendlier in a long outage,
  but the owner of the server finds out from the damage.
- **Keep all bans in memory.** Right for a few hundred, not for an imported
  list with a hundred thousand, and in network mode it would be a copy that
  can be out of date.
