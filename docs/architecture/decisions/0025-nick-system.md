# 0025 - Nick System

## Status

Accepted (1.7.0), amended in 2.6.0: staff who may not see real names are not
told them, the game's whispers know nicks, and Paper gets the real name whenever
it writes one down - see the end of the decision.

## Context

Staff want to play unrecognised - to watch a suspected cheater, or just to
play without being asked for help every minute. A nick has to hold up
everywhere a player looks: the chat, the tab list, the name above the head,
the skin, tab completion, the social interactions screen. Those last few
come from the client's player list, which carries the profile name - a
display name or a tab-list name alone leaks the real name through every one
of them.

At the same time UniversalAdmin keeps records about players: punishments,
notes, reports, the audit log, the shared player profiles. Those must stay
attached to the real person, whatever name they played under.

The rules forbid packet hacks and NMS in the core.

## Decision

- **A built-in module (`core:nick`)** with `/admin nick <name|random>
  [skin|own|random]`, `/admin nick off [player]`, `/admin nick list`,
  `/admin unnick [player]` (shortcuts `/nick`, `/unnick`), a menu page, a
  profile button and the permissions `universaladmin.nick.use`, `.others`
  and `.see`.
- **The profile is the nick.** A nick is put on with Paper's
  `Player#setPlayerProfile`: same UUID, the nick as the name, the skin of
  another account (Mojang-signed textures, looked up through Paper's profile
  completion and stored with the nick). Every client then shows the nick in
  the tab list, above the head and in its name lists, and
  `Player#getName()` returns it to every plugin - chat formats, death
  messages and join messages follow without UniversalAdmin knowing them.
  The display name is set to the nick as well.
- **Put on while joining.** A stored nick is loaded during the async login
  check and set at `PlayerJoinEvent` (lowest priority), before Paper
  announces the player to anyone - no flicker, no respawn. Set later (by
  `/nick`), Paper re-shows the player to everyone and respawns them in place
  for themselves.
- **Records keep the real identity.** `PlayerNames.real(...)` (API 1.6)
  answers the real name of a nicked player; actors (who did something),
  punishments, notes, reports, inventory edits, the player profiles and the
  maintenance allowlist use it. The audit service additionally normalises
  every entry's actor and target by UUID and keeps the nick in the
  metadata (`actor-nick`, `target-nick`), so nothing recorded by a module
  that only knew the nick ends up under the nick. **Actions a nicked staff
  member takes run under their real name** - a nick hides who you are while
  you play, not who punished someone.
- **Who sees through it.** Staff with `universaladmin.nick.see` see the real
  name next to the nick in UniversalAdmin's player lists, on the profile and
  in `/admin nick list`; everyone else sees a nicked player like any other.
- **Names.** A nick is a valid Minecraft name that nobody is shown under
  right now (online here, online elsewhere in the network, another nick)
  and - unless `nick.allow-known-names` - that no player who has played here
  has. `ua_nicks` (migration 1017) has a unique index on the lower-case
  name, which settles a race between two servers. A player whose real name
  is somebody's nick takes it back when they join: that nick ends.
- **Across rejoins and the network.** The nick is stored in the shared
  database; with `nick.restore-on-rejoin` (default) it is put back on every
  join, otherwise only on a server switch (still listed on another server,
  the rule of ADR 0019). A change is announced on the network topic
  `core:nick`, and every server reloads all stored nicks once a minute, so
  `Nicks` (API 1.6) knows the nicks of players on the other servers too.
- **Extension API.** `dev.universaladmin.status.Nicks` (a service while the
  module runs): `nick(UUID)`, `byName(String)`, `active()`, and the
  permission constant `SEE_REAL_NAME`; plus `PlayerNames.real` and
  `PlayerNames.revealedTo(viewer, id)`. UniversalAdmin TAB uses them to give
  nicked players the tab-list group of an ordinary player.
- **Vanish metadata.** Unrelated to nicks but found on the way: vanish now
  also sets the `vanished` player metadata every vanish plugin sets, so
  other plugins (TAB, map plugins) recognise UniversalAdmin's vanish.

- **Who may not know (2.6).** A real name in an answer gives a nick away as
  much as a list does, and so does an answer that connects the two names. So
  whoever lacks `universaladmin.nick.see` is told **the name they used
  themselves**, and never the other one:
  - Asked for by the nick, a player is called by the nick, also after they have
    left (`Nicks#kept`): whoever is banned is gone at once, and the staff still
    have to find the ban.
  - Asked for by the real name, a nicked player **is not online**
    (`PlayerNames#isBehindNick`), with the same words and, on the profile, the same
    last seen as before they joined. A punishment by the real name still works:
    it is meant for the account.
  - In a menu they have two players in front of them: the nick, who is online, and
    the real name, who is not. The search, the filters and the pages about a player
    keep them apart - whether they are here, on which server, in which skin
    (`Whereabouts`, `GuiItem#playerHead` with the viewer). What was recorded about a
    player is called by the nick where the page was opened for the nick, and by the
    real name where it was opened for that one (`PlayerNames#inRecordOf`).
  - Lists and announcements about many players say the nick, each reader for
    themselves (`PlayerNames#shownTo`, `Notification#personal`), also for records
    from before the nick. A search through such a list has to compare with what the
    list shows (`PlayerNames#nicksTo`): an entry found by the real name and shown
    by the nick connects the two.
  - Lists of accounts - whitelist, maintenance, ranks, offline players - keep the
    real name and show no nick. A nick put on such a list is stored as the account.
    A name typed to take somebody off means the account of that name first, and
    the one who has it as a nick only if there is none.
  - Two pages about one player must not say the same thing that nobody else has:
    the page of a nick leaves out the UUID, the first join, the playtime and the
    respawn point, and the account was last seen before the visit that goes on
    (`player_profiles.seen_before`, on every server of the network).
  - A refusal says no more than the rest: whose nick has ended, a name that was
    guessed and one that nobody has get the same answer, also from `/nick` and
    `/unnick`.
  - The name that was asked for travels with the action (`ActionContext#asked`)
    and never into a record: what is stored and audited is the real name.
  - One rule decides all of this: `PlayerNames#mayKnow`. Everything else in
    `PlayerNames` and `Whereabouts` asks it. Both are in the API, because an
    extension that says something about an online player has the same question.
- **The game's whispers (2.6).** `/msg`, `/tell` and `/w` are the only commands of
  the game that everybody may use and that take a player's name. `VanillaWhispers`
  replaces the name in the line, right before the game reads it: a nick by the
  name the game knows, the name of somebody the sender may not know to be online
  by one nobody can have. The game answers itself, in its own words and in the
  same tick. A command of that name from another plugin is not touched.
- **Paper only ever writes down the real name (2.6).** It does so twice, each time
  from the profile the player has at that moment: when they respawn, into the index
  that finds online players by name, and after they have left, into their data
  (`bukkit.lastKnownName`, which is what `OfflinePlayer#getName` answers). With the
  nick on, the index kept the nick after it had ended or was somebody else's, and a
  ban by it hit the wrong account. So the own profile is put on right before both,
  hidden from everybody so that the name does not flash up: from the end of
  `PlayerRespawnEvent` to the first event after the respawn, and from the end of
  `PlayerQuitEvent`. Every other plugin sees the nick in all of these events. The
  first event is `PlayerPostRespawnEvent`, `PlayerChangedWorldEvent` if they respawn
  in another world, or `PlayerAdvancementCriterionGrantEvent` if 1.21.7 announces an
  advancement for that before it.
- **When the server stops, whoever has a nick is hidden before it comes off (2.6)**,
  for the same reason: the own name is what the server saves then. If only the module
  stops they stay visible and are shown as themselves.
- **Names are looked up as if that had failed.** The data of a player who died under a
  nick before 2.6 has the nick, and so does whatever Paper saves while they play if the
  server then crashes. `PlayerNames#of` therefore asks the stored nicks, then what
  UniversalAdmin remembers, then the server's list of logins, and only then the saved
  data. A player found by name counts only if they are called that now, by the nick
  or by the real name (`Arguments#onlinePlayer`).

## Consequences

- Paper finds online players by the name they joined with
  (`Bukkit#getPlayerExact`, vanilla commands such as `/tp`) and does not
  update that index when the profile changes: other plugins' and vanilla
  commands keep finding a nicked player by their real name, and not by the
  nick (UniversalAdmin's own commands and the game's whispers aside).
- A respawn under a nick sends the player their own profile twice, and everybody
  else sees them come back a tick later. Code that runs inside the respawn, after
  the event, reads the real name.
- A whisper whose name was replaced arrives unsigned: the signature covers the
  text of the command, and Paper drops it when a plugin changes the line.
- The signed data of a skin contains the name of its account. A nick with the
  player's own skin hands it to every client, and nothing can be done about it:
  a client does not show a skin whose data was changed.
- The nick somebody has now is what staff who may not know read in old records,
  too: when it starts or ends, the name in the entry changes for them.
- What was already stored under a nick as the real name, by a ban after such a death
  before 2.6, stays that way. It cannot be told from a real name.
- The UUID stays the player's own - a client mod that shows UUIDs, or the
  UUID hover of a name in chat, leads to the real account. Death messages
  lose that hover for nicked players; other messages built by vanilla or
  other plugins may keep it.
- Prefixes and sorting of a tab-list plugin still follow the player's
  permission group - with TAB, UniversalAdmin TAB fixes that; other plugins
  need their own configuration.
- Proxy-side features (a proxy chat, a proxy tab list) see the real name:
  the nick lives on the Paper servers.
- Mojang's lookup is rate-limited; skins are cached for an hour, and a
  stored nick never needs a lookup again.

## Alternatives

- **Packet rewriting** (ProtocolLib, as most nick plugins do): exact control
  over what every viewer sees, including per-viewer real names - but packet
  hacks are excluded from the core, and every Minecraft version breaks them.
  A packet-based extension stays possible on top of the `Nicks` API.
- **Changing the name at login** (`AsyncPlayerPreLoginEvent#setPlayerProfile`):
  the server would know the player only by the nick, but the server's user
  cache and every other plugin's records (permissions, economy) would store
  the nick as the player's name, and the next `/ban <nick>` could hit the
  wrong account.
- **Display name and tab-list name only**: simple, but the real name stays
  in the client's player list - tab completion and the social interactions
  screen show it - and above the head.
