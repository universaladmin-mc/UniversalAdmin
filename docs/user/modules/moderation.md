# Moderation

The Moderation module is a fully standalone punishment system - kick, ban,
temp-ban, IP ban, mute, temp-mute, and warn, plus unban/unmute/remove-warn -
built entirely on the existing Module/GUI/Action/Audit/Settings
infrastructure, the same way Players is. It has **no dependency on any
external moderation plugin** (Essentials, LiteBans, AdvancedBan, or
otherwise); every punishment is its own row in UniversalAdmin's own
database, every mutation is an `Action` run through `ActionExecutor` (so
it's permission-checked and audited the same way regardless of frontend),
and enforcement (join-time ban check, chat-time mute check) is UniversalAdmin's
own Bukkit/Paper listeners.

Open via `/admin` → **Moderation** (needs `universaladmin.moderation.use`),
or **All about punishing** on a player's profile (Players module, if both
modules are enabled - see "Cross-module link" below).

This module also owns Vanish, Freeze, Godmode, No-Collision, and Staff Mode
- see [docs/user/modules/staff-tools.md](staff-tools.md) for those. Freeze
is a punishment type here (see below); the rest are self-directed staff
toggles documented separately since they aren't "punish another player"
actions.

## Punishment model

Every punishment type is one row in the `punishments` table (see
"Database" below), including kicks and warns - "All punishments" is a
single query over one table, not a union of several. A punishment record
carries: id, type, target UUID, target's last known name, target IP
(IP bans only), acting UUID/name (null actor UUID for console/system),
reason, created-at, expires-at (`null` = permanent), active, revoked-at,
revoked-by, and a small metadata map.

"Currently in force" is **never** decided by a stored flag alone - every
check (join, chat, the lists in the menu) computes it live as
`active AND (expires_at IS NULL OR expires_at > now)`. The `active` column
itself only changes on an explicit revoke (Unban/Unmute/Remove Warning) or
the optional hourly housekeeping sweep that flips overdue rows for cleaner
history display - never on a per-punishment scheduled timer. This is
deliberate: a fleet of Bukkit tasks, one per active temp-ban, doesn't scale
and doesn't survive a restart cleanly; a query-time expiry check does both.

## Punishment types

| Type | Duration | Notes |
|---|---|---|
| Kick | instant | Also recorded for history, immediately inactive |
| Ban | permanent | |
| Temp Ban | temporary | Requires a duration |
| IP Ban | permanent or temporary | Captures the target's current IP - requires them to be online |
| Mute | permanent | Blocks the chat and the ways around it - see [Ways around a mute](#ways-around-a-mute) |
| Temp Mute | temporary | Requires a duration |
| Warn | permanent | Removed one at a time via Remove Warning, never bulk-cleared |
| Freeze | permanent | Blocks movement/teleport/interaction/inventory/commands (configurable) - see [staff-tools.md](staff-tools.md#freeze) |

Issuing a Ban/IP Ban immediately kicks the target if they're online; a Mute
sends them a notice instead (they stay connected, just can't chat). An IP
Ban disconnects everyone who plays from that address, not only the player it
was issued for - except the staff member who issued it. `/checkban` and the
alt detection know a player's IP ban, too.

## Enforcement

- **Join** - `ModerationJoinListener` handles `AsyncPlayerPreLoginEvent`
  (before a `Player` object even exists, off the main thread): checks for
  an active ban by UUID, then by IP if none was found by UUID, and denies
  the login with a localized message (reason + expiry, if temporary) if
  either matches. If the database gives no answer,
  `database.when-login-check-fails` decides - see
  [Database](../database.md#when-the-database-stops-answering).
- **Chat** - `ModerationChatListener` handles the modern Paper
  `io.papermc.paper.event.player.AsyncChatEvent` (not the deprecated Bukkit
  `AsyncPlayerChatEvent`): cancels the message and notifies the player if
  they have an active mute. Mutes are loaded during the login and kept in
  memory, so chatting does not ask the database.
- **Commands and writing** - `MuteGuardListener`, see
  [Ways around a mute](#ways-around-a-mute).

- **Warnings** - shown right away to a player who is online, and at the next
  join to one who is not, see [Warnings for somebody who is
  offline](#warnings-for-somebody-who-is-offline).

Both listeners are pure event-to-service-call translation - the actual
"is this in force" decision lives in `PunishmentService`, not the listener.

## Punishment numbers

Every punishment has a number, also those from before 2.5 and imported ones.
In a network it is the same on every server.

- **Players** see it below the reason: "Ban #1234" on the ban screen, and the
  same for kicks, mutes and warnings. "I am ban 1234" is all they have to say
  in a ticket. Who issued the punishment stays hidden, as before.
- **Staff** see it in the notice about a punishment, in `/history`, in
  `/checkban`, in the menus and in the audit log. In the chat it can be
  clicked.
- `/admin punishment 1234` (or `#1234`) shows everything about it: player,
  reason, who, when, how long, whether and by whom it was lifted, the template
  - and the notes. The buttons below open the player's profile, lift the
  punishment and write a note.
- `/admin punishment 1234 lift` lifts exactly this punishment, and so does the
  button in the menu. If the player has another ban or mute in force, it stays,
  and the answer names it: "Lifted ban #1234. Steve stays banned because of
  #1250." Only the [rank](../team.md) of whoever issued this one counts.
  `/unban` and `/unmute` end every ban or mute of the player, as always.
- An IP ban imported from another plugin can be without a player. It is then
  called "IP address"; the address itself is only shown with
  `universaladmin.players.ip`.
- A remote console (RCON) hangs up before a command that asks the database
  first can answer, so read a punishment on the server's own console.

To hide the number from players, set the texts in
`moderation.enforcement.number` to `""` in your
[language file](../configuration.md#localization).

### Your own line on the ban screen

```yaml
moderation:
  ban-screen:
    extra-line: "<gray>Appeal: <white>https://example.com/appeal"
```

It comes last on every ban screen, also when a player is kicked because of
the ban. MiniMessage as everywhere, `\n` starts another line, also typed into
the settings menu. Empty (the default) = nothing changes. Players cannot click
on a ban screen, so click and hover tags are left out, and so are the few tags
that need a running game, like `<selector:...>`; keep the address short.
If you run UniversalAdmin on the proxy, set `messages.extra-line` there, too -
see [network.md](../network.md).

### Notes on a punishment

`/admin punishment 1234 note Clip: https://example.com/clip`, or **Notes** on
the detail page of a punishment: what was seen, a link to a recording, what
came out of the talk with the player. Shown with who wrote it and when.

- Staff with `universaladmin.moderation.notes` see and write them - the same
  permission as for [staff notes](#staff-notes) about a player. Whoever may
  open the audit log can read them there, too.
- Nobody sees the notes on their own punishment or adds one, also not on the
  team - except in the audit log, for those who may open it.
- Addresses starting with `https://` can be clicked and are shown in full.
  The server never opens them. For `§` the chat shows `&`, because the game
  takes it for a colour.
- A note stays: it cannot be changed or deleted, and nothing deletes it
  automatically. Write another one to correct it. Every note is in the audit
  log.
- As many notes as you like. One holds what fits into a line of chat or the
  text field, from the console up to 512 characters.
- If their database table cannot be created, the server log says so at the
  start and only the notes are off.

## GUI flow

A player's profile has the most common punishments in one row; **All about
punishing** opens the punish page of that player (also `/punish <player>` and
`/admin moderate <player>`):

- **Punish** - with a template, warn, mute, kick, freeze, ban, IP ban. Each
  button has its own place and is only there with the permission. One that
  cannot work right now is grey and says why: a kick needs the player online
  (here or on another server of the network), an IP ban needs them on this
  server.
- **Lift** - only what is in force: unban (asks first, because reason and
  rest of the time are gone with it), unmute, unfreeze, take back a warning
  (opens the warnings that count). Who punished and why stands below.
- **Look up** - history, notes, second accounts and reports with their numbers,
  and the profile.

Punishing is **one form** (a Paper dialog, see
[ADR 0023](../../architecture/decisions/0023-dialog-forms.md)) that names the
player and what will happen to them:

- **Reason** - a list and a text field; what is typed wins. The list comes
  from the language file (`moderation.reasons`), or from
  `moderation.reasons.presets` if you put your own reasons there.
- **Duration** - only for mutes and bans, from
  `moderation.durations.presets` or typed (`30m`, `12h`, `1d12h`,
  `permanent`). "Permanent" is the last choice and only there for staff who
  may mute or ban without an end; staff who may only do it for a while do not
  see it.
- **Mute in** - only while a voice chat is connected
  ([UniversalAdmin Voice Chat](../../extensions/voicechat.md)): chat and
  voice chat, chat only, or voice chat only - see
  [Chat, voice and full mutes](#chat-voice-and-full-mutes).

Nothing is chosen beforehand. Without a reason or a duration the form comes
back with what was typed and says what is missing. Sending it punishes -
except a **ban** or an **IP ban**, which asks once more with a button that says
what happens ("Ban for 1 day"). Before an IP ban it also says who else plays
from that address and would be locked out: by name for staff with
`universaladmin.players.ip` or `universaladmin.moderation.alts`, otherwise how
many. Both questions are skipped if `gui.confirmations` is off.

The Moderation home page (`/admin` → **Moderation**) has a row per question:

- **Punish** - players online, or find a player; their profile has everything
  about punishing.
- **Look up** - what is in force right now, who is banned, muted or frozen, the
  warnings that count, and all punishments, each with its number. A warning
  holds nobody back, so it is not among what is in force.
- **Your switches** - vanish, staff mode, godmode and collision for yourself, see
  [staff-tools.md](staff-tools.md).

### The punishment list

Each of those buttons opens the same list, newest first, with another filter;
a player's **Punishment history** does, too. It goes back to the first
punishment there is. At the bottom:

- **Filter** - whose punishments, by whom, which kind, and whether they are
  still in force. The parts add up, and the button says what is set. Staff punish
  under their real name, so "by whom" finds nothing for a [nick](nick.md), unless
  you may see whose it is.
  **Clear the filter** goes back to what the list was opened with.
- **Only what is in force** - one click.
- **Search** - a part of the player's name or of the reason, or a
  [number](#punishment-numbers) such as `#1234`. A name is found as the list shows
  it to you.

An entry says what it was and for how long, its number, and what became of it:
in force with the time left, **lifted** (by whom and when) or **expired**. A
click opens it: with reason, template, times and - in a network - the server it
was issued on (since 2.5), for a warning also
[whether the player has seen it](#warnings-for-somebody-who-is-offline), its
[notes](#notes-on-a-punishment), the profiles of the player and of whoever
punished them, all punishments of the player, and the button that lifts this
one and no other. That one is grey once there is nothing left to lift; lifting
a ban asks first.

## Warnings for somebody who is offline

A warning - from the menu, a command, a [template](#punishment-templates),
Discord, the chat protection or another server - waits for a player who is
offline. When they are back they read

> You were warned 2 days ago: spam (warning #1234) [Understood]

Several of them, and [what came of their reports](reports.md#for-players),
are one message.

- **When:** a few seconds after joining, as soon as the player walks a block or
  writes in the chat. Before the password an auth plugin refuses both, and so
  does being frozen - they read it afterwards. A mute makes no difference. An
  auth plugin that lets players walk before the password (AuthMe with
  `allowMovement: true`) cannot be recognised: whoever joins under that name
  may read it then.
- **Once:** shown is done, in a network on whichever server they join first.
  The click on **[Understood]** is voluntary: repeating the message until then
  would annoy everybody who read it and did not click.
- **Not told:** a warning that was removed in the meantime, one older than
  `notices.wait-for` (90 days), and any from before the update to 2.5.
  `notices.wait-for: 0s` switches this off; in a network each server decides
  for itself, and what one does not tell waits for the others.
- As in the message to a player who is online, the staff member is not named.

**Staff see whether it was read:** the detail page of a warning, `/history` and
`/admin punishment <number>` say "not seen yet", when the player saw it, or when
they confirmed it. That is kept for a year; older warnings, and those from
before 2.5, say nothing about it.

## Commands

Every punishment is also a command - `/admin ban Steve 7d griefing` or just
`/ban Steve 7d griefing` (a duration right after the name turns ban/mute/
ipban temporary). `/history <player>` lists everything with
[numbers](#punishment-numbers), `/admin punishment <number>` shows one of them,
`/checkban <player>` shows what is active right now, `/unwarn <number>` removes
a warning. Without a reason, the localized "No reason given" is used.
`/chatmute` and `/voicemute` (each with an optional duration) mute in the
chat or the voice chat only. Full list: [commands.md](../commands.md#moderation).

## Chat, voice and full mutes

A mute has a kind ([ADR 0022](../../architecture/decisions/0022-mute-kinds-and-voice-chat.md)):

| Kind | Command | Text chat | Voice chat |
|---|---|---|---|
| Full | `/mute`, `/tempmute` | blocked | blocked |
| Chat only | `/chatmute` | blocked | free |
| Voice chat only | `/voicemute` | free | blocked |

- Without a voice chat nothing changes: a mute blocks the chat, as before.
  The voice part needs [UniversalAdmin Voice Chat](../../extensions/voicechat.md)
  on every server where players talk; `/voicemute` and the "Mute in" choice
  only appear while it runs.
- Every mute from before 1.5.0 is a full mute.
- `/unmute` lifts every kind at once. The notice the player gets, the staff
  notification, the history and `/checkban` say which kind it is.
- Templates take `chatmute [duration]` and `voicemute [duration]` steps.
- In a network, a mute reaches the voice chat on every server right away -
  the network message that announces it also refreshes the player's status
  there.

### Ways around a mute

A mute that covers the text chat also stops

- **commands others read**: `me`, `say`, `msg`, `tell`, `w`, `whisper`, `m`,
  `pm`, `dm`, `r`, `reply`, `mail`, `teammsg` and `tm`. Edit the list with
  `moderation.mute.blocked-commands` (without the slash). Aliases and the
  long form (`/minecraft:tell`) count as well, every other command works as
  usual. An empty list means a mute only blocks the chat.
- **writing in the world**: text on signs, in books, and new names in an
  anvil. Repairing and combining still work. Off with
  `moderation.mute.block-writing: false`.

`/report` stays open to muted players, and muted staff can use staff chat.

## Punishment templates

Templates make punishments consistent across a team and escalate on their
own: `/punish Steve spam` warns Steve the first time, mutes him for an hour
the second time, and so on. They live in
`plugins/UniversalAdmin/punishment-templates.yml`, written on the first
start in the server's language with five examples (spam, insults,
advertising, griefing, cheating):

```yaml
default-window: 90d

templates:
  spam:
    name: "Spam"
    reason: "Spam"
    steps:
      - warn
      - mute 1h
      - mute 1d
      - ban 7d
  cheating:
    name: "Cheating"
    reason: "Unfair advantages (hacked client)"
    window: 0
    steps:
      - ban 30d
      - ban
```

- **A step** is `warn`, `kick`, `mute [duration]`, `chatmute [duration]`,
  `voicemute [duration]` or `ban [duration]`; without a duration mutes and
  bans are permanent.
- **Which step**: the number of the player's earlier punishments with the
  same template within the window decides - none: the first step, one: the
  second, and so on; after the last step the last one repeats. `window` per
  template (or `default-window`, 90 days); `0` or `forever` = every earlier
  use counts. Lifted bans and mutes still count, removed warnings do not -
  removing a warning is how a mistake is taken back.
- **Where**: `/punish <player> <template> [note]` (the note is added to the
  reason); the **With a template** button on the profile and the punish page,
  which shows the step each template would give this player (`/punish <player>`
  opens that menu, as before 1.3.0; from the console it lists the
  templates instead); and `/punish` in the Discord bot.
- **Permissions**: `universaladmin.moderation.punish`, plus the permission
  of the step's punishment (`warn`, `kick`, `mute`/`tempmute`,
  `ban`/`tempban`) - a moderator who may not ban cannot ban through a
  template either; the reply says which step was refused.
- **Underneath** a template runs the normal punishment action, so
  enforcement, the network, staff notifications and the audit log work as
  for any punishment; the punishment remembers its template (history and
  detail page show it).
- Changes to the file apply after `/admin reload`; a broken template is
  skipped with a warning in the log, the others keep working. In a network,
  use the same file on every server - the punishments that count are shared
  anyway.

## Alt detection

Off by default (`moderation.alts.enabled: false`). Once switched on, every
login stores a keyed hash of the address the player connected from - never
the address itself - and accounts that share one count as possible second accounts:

- `/admin alts <player>` and the **Second accounts** button on a player's
  profile list them, with how many addresses they share and when they were
  last seen; banned accounts are marked.
- When a player joins who shares an address with a **banned** account, staff
  with `universaladmin.moderation.alts` get a hint - in a network on every
  server (`moderation.alts.notify-staff`).
- `moderation.alts.refuse-banned-alts: true` refuses such players instead;
  `universaladmin.bypass.alt-check` lets individual players in. It is off by
  default for a reason: families, schools, dorms and mobile networks share
  addresses too.
- Looking at someone's alts and deleting their addresses
  (`/admin alts <player> forget`, `universaladmin.moderation.alts.forget`)
  are both recorded in the audit log.

**What is stored**, in `ua_player_addresses`: the player's UUID and name, an
HMAC-SHA256 of the address - for IPv4 the whole address, for IPv6 its /64
network, because providers give every household one and devices keep
changing the rest - and when it was first and last seen. The key of the hash
is random, created once and kept in `ua_alt_key`, so every server of a
network computes the same hashes. Addresses not seen within
`moderation.alts.retention` (90 days) are deleted every hour, also while alt
detection is off. A hash is not the address, but whoever has both the
database and the key could test which address it was - there are only so
many IPv4 addresses. Treat the database as you treat the server logs, which
contain addresses anyway.

## Team notifications

Every punishment and pardon - from the GUI, a command or an extension - is
announced to other online staff with `universaladmin.moderation.notify`:
"Mod banned Steve (7d): griefing #1234". Switch it off for everybody with
`moderation.notify-staff: false`, or only for yourself with
`/admin alerts punishments off` - see [Alerts for staff](../alerts.md).

## Staff notes

Notes are short texts staff keep about a player ("verbal warning about
spawn-camping", "probably an alt of X"). They are never shown to the player.

- Profile → **Staff notes** lists them; **Add a note** writes one, a click on one
  asks whether to delete it.
- `/admin notes <player>` lists, `/admin notes <player> add <text>` adds,
  `/admin notes remove <id>` deletes.
- When a player with notes joins, staff with `universaladmin.moderation.notes`
  get a clickable hint (`moderation.notes.join-alert`) - not about a
  [vanished](staff-tools.md#vanish) player they cannot see.

**Notes about a member of staff are for the others.** Whoever has the
permission and a note about themselves reads it nowhere: the button on their
own profile is grey, `/admin notes <own name>` and the hint when they join say
nothing about it, and the number of such a note does not exist for them. They
are not told whether there are any either. Owners and operators are excepted -
nobody is above them (see [Staff ranks](../team.md)).

Adding and removing notes is audited, with the text: whoever may open the
[audit log](../audit-log.md) (`universaladmin.audit.view`, from the rank
moderator on) finds it there, also in an entry about themselves.

## Profile button

The Players module's profile page shows the punish row and an **All about
punishing** button that opens the punish page of that player. They are contributed through the
platform's `PlayerMenuRegistry` - neither module imports the other, and an
extension can add its own profile buttons the same way. If Moderation is
disabled, the buttons simply aren't there.

## Who may punish whom

Whoever has the permission can punish players without a rank. Against staff,
the rank decides: nobody can act against somebody with a higher or the same
[rank](../team.md), and only operators and owners against an operator (after an
update once you [switch that on](../team.md#protect-operators)). Nobody can lift
a ban, mute, freeze or warning of somebody with a higher rank either. An IP ban
is refused if somebody like that plays from the same address. The console is
never refused. The rules in full:
[Who can act against whom](../team.md#who-can-act-against-whom).

An extension can add a rule of its own, see
[Writing an extension](../../extensions/getting-started.md#7-example-who-may-act-against-whom).

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.moderation.use` | op | Open the Moderation GUI |
| `universaladmin.moderation.view` | op | View punishment history, warnings, bans, and mutes; `/admin punishment <number>` |
| `universaladmin.moderation.kick` | op | Kick a player |
| `universaladmin.moderation.ban` | op | Permanently ban a player |
| `universaladmin.moderation.tempban` | op | Temporarily ban a player |
| `universaladmin.moderation.ipban` | op | Ban a player's IP address |
| `universaladmin.moderation.mute` | op | Permanently mute a player |
| `universaladmin.moderation.tempmute` | op | Temporarily mute a player |
| `universaladmin.moderation.warn` | op | Warn a player |
| `universaladmin.moderation.punish` | op | Punish with a template (each step also needs its own punishment's node) |
| `universaladmin.moderation.unban` | op | Revoke an active ban |
| `universaladmin.moderation.unmute` | op | Revoke an active mute |
| `universaladmin.moderation.removewarn` | op | Remove a single warning |
| `universaladmin.moderation.freeze` | op | Freeze a player |
| `universaladmin.moderation.unfreeze` | op | Unfreeze a player |
| `universaladmin.moderation.notes` | op | Read/write staff notes on players and on punishments, get the join hint |
| `universaladmin.moderation.notify` | op | Be told when staff punish or pardon someone |
| `universaladmin.moderation.alts` | op | See second accounts, get the hint when one of a banned account joins |
| `universaladmin.moderation.alts.forget` | op | Delete the stored addresses of a player |
| `universaladmin.bypass.alt-check` | op | Join although an account sharing the address is banned (with `refuse-banned-alts`) |

See [docs/user/permissions.md](../permissions.md) for how these fit into
the platform-wide list, and [staff-tools.md](staff-tools.md#permissions)
for Vanish/Godmode/Collision/Staff Mode's nodes.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `moderation.reasons.presets` | empty | Your own list of reasons offered for a punishment. Empty: the list of the language file (`moderation.reasons`) |
| `moderation.durations.presets` | 10m, 30m, 1h, 6h, 1d, 3d, 7d, 30d, permanent | Duration presets offered in the GUI wizard (and in tab completion) |
| `moderation.mute.blocked-commands` | me, say, msg, tell, w, whisper, m, pm, dm, r, reply, mail, teammsg, tm | Commands a muted player cannot use (empty = a mute only blocks the chat) |
| `moderation.mute.block-writing` | true | A muted player cannot write on signs, in books and on items |
| `moderation.notify-staff` | true | Announce punishments/pardons to staff |
| `moderation.ban-screen.extra-line` | (empty) | Your own line at the end of the ban screen - see [Your own line](#your-own-line-on-the-ban-screen) |
| `moderation.notes.join-alert` | true | Hint for staff when a player with notes joins |
| `moderation.alts.enabled` | false | Alt detection on/off - see [Alt detection](#alt-detection) |
| `moderation.alts.retention` | 90d | How long a login address is kept (at least 1d) |
| `moderation.alts.notify-staff` | true | Hint for staff when an alt of a banned account joins |
| `moderation.alts.refuse-banned-alts` | false | Refuse such players instead |
| `moderation.expiry.date-pattern` | yyyy-MM-dd HH:mm | Date format for punishment times in chat and on the ban screen; menus write dates the way the language does |
| `moderation.expiry.show-timezone` | true | Append the server time zone to dates |

All of them are ordinary settings - editable in `config.yml` or in-game
under `/admin` → Settings → moderation. A custom reason/duration is always
available alongside the presets. Vanish, freeze and staff-mode settings are
listed in [staff-tools.md](staff-tools.md).

## Database

`punishments` (id, type, target_id, target_last_known_name, target_ip,
actor_id, actor_name, reason, created_at, expires_at, active, revoked_at,
revoked_by, metadata, template, mute_kind) - created by `ModerationPunishmentMigration` (version
1002), `template` added by `PunishmentTemplateMigration` (version 1013, with an
index on `(target_id, template)`), `mute_kind` (`CHAT`/`VOICE`/`FULL`, empty
reads as `FULL`) by `MuteKindMigration` (version 1016); `ModerationPunishmentIndexMigration` (version 1003) indexes
`(target_id, type, active)` for the join check, `(active,
expires_at)` for the housekeeping sweep, and `target_ip` for the IP-ban
join check. Staff notes live in `ua_player_notes` (`PlayerNotesMigration`,
version 1008); alt detection uses `ua_player_addresses` (player, address
hash, name, first and last seen; index on the hash) and `ua_alt_key`
(`AltsMigration`, version 1015). Notes on punishments live in
`ua_punishment_notes` (`PunishmentNotesMigration`, version 1 of
`core:moderation`), found by `punishment_id`; the number of a punishment is
its `id` ([ADR 0040](../../architecture/decisions/0040-punishment-numbers-and-notes.md)).
Who has seen which warning is in `ua_player_notices` (namespace
`core:notices`): the number of the warning, the player and three points in
time, no texts. Lines older than a year are deleted.

## Tests

`DurationParserTest` (every preset shape, compound durations, invalid
input, `permanent`/`perm`), `PunishmentServiceTest` (in-memory repository
fake - issuance, expiry, revoke), `JdbcPunishmentRepositoryTest` (real
temp SQLite - save/find/query, expiry-boundary correctness, the bulk
expiry sweep, and two punishments racing to revoke the same row
concurrently - only one may win, guarded by `WHERE id = ? AND active =
TRUE` on the `UPDATE`), and `ModerationActionsWiringTest` (permission/
module/validator wiring, mirroring `PlayerActionRegistrarTest`).
