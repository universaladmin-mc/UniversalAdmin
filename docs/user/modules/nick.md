# Nick

Staff play under another name and skin - to watch a suspected cheater, or
just to play without being recognised. The nick is everywhere a player
looks: the chat, the tab list, the name above the head, the skin, tab
completion, join and quit messages, death messages. UniversalAdmin keeps the
real identity in its records, and staff who may see it see it. A nick is made
for people who look at the game, not for somebody who searches: read
[what it does not hide](#what-a-nick-does-not-hide) before you rely on it. Why
it works the way it does:
[ADR 0025](../../architecture/decisions/0025-nick-system.md).

## Commands

| Command | What it does |
|---|---|
| `/nick <name>` | Play as `<name>` - with the skin of the account called that, if there is one |
| `/nick <name> <account>` | Name and skin chosen separately: the skin of `<account>` |
| `/nick <name> own` | Keep your own skin |
| `/nick <name> random` | A skin from `nick.random-skins` |
| `/nick random` | A made-up name (or one from `nick.random-names`) and a random skin |
| `/unnick` or `/nick off` | Be yourself again |
| `/unnick <player>` or `/nick off <player>` | End another player's nick (`universaladmin.nick.others`) |
| `/nick list` | Every nick shown right now, with the real name, skin and server (`universaladmin.nick.see`) - without vanished staff you do not see |

The commands are also `/admin nick ...` and `/admin unnick ...`; `/nick`
and `/unnick` are shortcuts while `commands.shortcuts` is on. The same is
in `/admin` → **Nick**: a random nick in one click, a form for name and
skin, and - for staff who may see real names - every active nick, a click
ends it.

## Which names are allowed

- A valid Minecraft name: 3-16 letters, digits or `_`.
- Nobody may be shown under it right now - not a player online here or on
  another server of the network, not another nick.
- Not the name of a player who has played here (on any server sharing the
  database), unless `nick.allow-known-names` is on - so a nick never
  impersonates one of your players.
- Not a nick an offline player keeps for when they come back.

When a player joins whose name is somebody's nick, that nick ends: the
name is theirs. That goes for the nick of somebody who has left, too; they are
told when they come back.

A refused name does not tell why more than it has to: "has played here" is the
answer for everybody you cannot see, whether they left long ago, are vanished or
play under a nick. With `nick.allow-known-names` on it is different: the name of
somebody who has left is free then, so a name that is refused belongs to somebody
who is here.

## Who sees the real name

- **Everyone else** sees a nicked player like any other player.
- **Staff with `universaladmin.nick.see`** see the real name in the player
  list (a "Nick of ..." line and search by the real name), on the profile
  (the **Nick** button), in `/nick list` and in the announcements to staff.
  Commands find the player by the nick and by the real name.
- **Staff without it** read the nick, in every answer, announcement and menu
  of UniversalAdmin. They look a player up by the nick, also after the player
  has left: `/ban Thistle`, `/history Thistle` and `/unban Thistle` all work.
  If they ask for the real name - in a command, in the search of the menu or in a
  filter - they get somebody who is offline, and nothing says that it is the one
  behind the nick. The same goes for commands from Discord, where the roles
  decide. In the staff chat they read the nick as well. With
  `universaladmin.nick.others` they can end a nick by its name, and the answer does
  not say whose it was.
- **The page of a nick**, in the menu and in `/admin info`, has no UUID, no first
  join, no playtime and no respawn point for them: the page of the account has the
  same ones.
- **The records keep the real identity.** Punishments, notes, reports,
  inventory edits, the player profiles and the audit log store the real
  player. The audit log also shows it to everybody who may read it, and keeps
  the nick in the entry's metadata (`actor-nick`, `target-nick`).
- **What you do as staff has your real name.** A nicked staff member who bans,
  kicks or locks the chat does so as themselves - the announcement names
  them. A nick hides who you are while you play, not who punished someone. A
  report you file while you play is different: staff who may not know read
  your nick. They also read it as the one who handles a report.

## Private messages

The game's own `/msg`, `/tell` and `/w` know players by the name they joined
with. UniversalAdmin makes them work with a nick:

- `/msg <nick>` reaches the player.
- `/msg <real name>` finds nobody, exactly as for a name nobody has. Staff with
  `universaladmin.nick.see` reach the player by both names.
- A [vanished](staff-tools.md#vanish) player is not found either, except by those
  who can see them.
- A nick that has ended finds nobody, or whoever wears it now.

A message to a nick arrives without the signature of its sender, because the
command was changed on the way. It reads the same, but it cannot be reported to
Mojang from within the game.

If another plugin has replaced these commands (EssentialsX, for example),
UniversalAdmin leaves them alone, and what they answer is up to that plugin.

## Across rejoins and the network

With `nick.restore-on-rejoin` (default) a nick stays until it is removed -
leave and come back, and you arrive under the nick. Without it, a nick ends
when its player leaves; switching servers in a network keeps it. A player
who no longer has `universaladmin.nick.use` when they join comes back as
themselves, and is told. Whoever loses it while they are on the server is shown
as themselves again within two seconds. A nick that comes along from another
server of the network stays, even where its player never had the permission.

In a network the nick is stored in the shared database: it follows its
player to every server, `/nick list` and the player list show the nicks of
the other servers too, and a nick ended on one server ends everywhere.
`/admin find`, `goto`, `send` and `bring` know somebody on another server by the
nick only, also for staff who may see the real name.

## What a nick does not hide

Some things lead to the real account, and UniversalAdmin cannot change them or
does not on purpose:

- **The UUID.** It stays the player's own, because everything a server stores
  about a player hangs on it. A client mod that shows UUIDs leads to the
  account.
- **Your own skin.** Mojang writes the name of the account into the data of a
  skin and signs it, and a client only shows a skin that is still as it was
  signed. With `/nick <name> own` everybody online receives that data, and with
  every other `/nick` that answers "with your own skin", for example because
  there is no account of that name. The game does not show the name, but a mod
  can read it. **Take another skin if that matters**: `/nick <name> <account>` or
  `/nick <name> random`. The data then names that account, so such a mod can
  still tell that you have a nick, but not who you are.
- **The moment you change.** Whoever is online sees one name go and another one
  come. Take the nick before you join, or while nobody is watching: with
  `nick.restore-on-rejoin` you arrive under it.
- **A server stop.** Older Minecraft versions, 1.21.11 for example, then write
  "... left the game" with the real name into the chat of everybody who is still
  online. 26.3 and newer do not.
- **What you do as staff** is announced with your real name, see above.
- **A punishment by the real name.** Staff without `universaladmin.nick.see`
  can still ban, mute, warn or freeze an account by its real name, and it hits
  the player behind the nick. Whoever sees that player leave at that moment
  knows.
- **Punishments, notes, reports and backups.** They belong to the account. Staff
  who look at them by the nick and by the real name find the same entries with the
  same numbers. The search of the punishment list finds a nicked player by the nick
  only, unless the reason has the other name in it.
- **The beginning and the end of a nick.** Old entries are called by the nick only
  as long as there is one. Whoever knows an entry, or looks at the list before and
  after, sees one name turn into the other.
- **The last visit.** While somebody plays under a nick, the lists say that the
  account was last seen before that. Once they have left, both were last seen at the
  same minute. In a network the other servers need up to five seconds to notice that
  somebody has come; until then their list says "just now".
- **The audit log** names real players. Give `universaladmin.audit.view` only to
  staff who may know them.
- **`/admin alts`** lists the other accounts of a player, which may well tell who
  it is. Give `universaladmin.moderation.alts` only together with
  `universaladmin.nick.see`.
- **Lists of accounts.** The whitelist, the players allowed during maintenance,
  the staff ranks and the lists of offline players name accounts, not nicks, and a
  nicked player looks offline there. Whoever puts a nick on the whitelist or
  allows one during maintenance does it for the account behind it: the answer
  says the nick, but whoever then reads the list finds the account.
- **Other plugins and the commands for operators.** `/tp`, `/data`, `/list uuids`
  and the like look for the real name and answer with the nick, and so do some
  plugins with their own `/msg`.
- **The console and the log files** of the server, also what is written in the
  staff chat.
- **Discord.** The [Discord extension](../../extensions/discord.md) posts real names,
  in the channel for the staff chat, too. Let only those read these channels who may
  know them.
- **The proxy.** Its chat, tab list and commands see the real name.

## Good to know

- **Other plugins** see the nick: `Player#getName()` returns it, so chat
  formats, scoreboards and placeholders such as `%player_name%` show the
  nick. Their own records (permissions, economy) stay with the player's
  UUID and real name. What the server itself saves about a player has the real
  name. Before 2.6 it was the nick for whoever left under it after a death, and
  other plugins read that name until the player comes back once.
- **Vanilla commands** for operators (`/tp`, `/give` ...) and plugins that look
  players up by their exact name find a nicked player by the real name, not by
  the nick - Paper keeps the name the player joined with for that. Plugins
  using `Bukkit#getPlayer(name)` find the nick too.
- Death messages lose the UUID hover of nicked players.
- A **tab-list plugin** still sorts and prefixes by the permission group.
  With [TAB](https://modrinth.com/plugin/tab-was-taken),
  [UniversalAdmin TAB](../../extensions/tab.md) shows nicked players in an
  ordinary group.
- Changing the nick respawns you in place for a moment, so your own client
  shows the new skin. On join it is set before anyone sees you.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `nick.restore-on-rejoin` | `true` | A nick stays when its player leaves and comes back |
| `nick.allow-known-names` | `false` | Allow nicks with the name of a player who has played here |
| `nick.skin-of-name` | `true` | `/nick <name>` wears the skin of the account called that, if there is one |
| `nick.random-names` | `[]` | Names `/nick random` picks from; empty = made-up names |
| `nick.random-skins` | `[MHF_Steve, MHF_Alex]` | Accounts whose skins a random skin comes from; empty = own skin |
| `modules.nick` | `true` | Switch the whole module off (restart) |

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.nick.use` | op | Nick yourself |
| `universaladmin.nick.others` | op | End other players' nicks |
| `universaladmin.nick.see` | op | See the real name behind a nick, and find the player by it |

## Audit log

Taking a nick (`core:nick.set`, the nick as new value, the skin in the
metadata) and ending one (`core:nick.clear`) are audited.
