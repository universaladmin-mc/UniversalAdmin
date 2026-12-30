# Changelog

Format follows [Keep a Changelog](https://keepachangelog.com/). Unreleased
changes accumulate under `[Unreleased]`; each release moves them into a
dated, versioned section below it (see
[docs/release/releasing.md](docs/release/releasing.md)).

## [Unreleased]

## [2.6.0] - 2026-12-30

Updates with a look first, for the extensions too, and a nick that keeps its secret.

### Added

- **Updates with a look first.** `/admin update` shows the installed and the newest
  version of UniversalAdmin and of every extension, with a link to what is new, and
  installs nothing yet. **[Install all]** or **[Only this one]** does, in the console
  `/admin update confirm` or `/admin update confirm <plugin>`. There is a page for it,
  too: `/admin` → Server → Updates. See [Updating](docs/user/installation.md#updating).
- The list says beforehand what would go wrong: a new major version, an extension
  that needs a newer UniversalAdmin (the two are then installed together), and an
  official extension that would not run any more with the new UniversalAdmin.
- An official extension that switched itself off at the start is in the list as well
  and can be updated there. The log says what it is missing.
- **Anonymous usage statistics count the official extensions, too**, with the same few
  values as UniversalAdmin and a random id of its own for each. The same switch,
  `telemetry.enabled: false`, turns all of it off. What is sent, and what this cannot
  hide, is in [Usage statistics](docs/user/telemetry.md#official-extensions).
- **The staff ranks know the official extensions.** Helpers and moderators look things
  up in CoreProtect and see WorldGuard's regions, admins roll back what one player did
  and change regions, owners do the rest, such as changing money. On an updated
  server nobody gets anything until you say so with `ranks.rights-version: "2.6"`.
  `/admin ranks` and **Staff & rights** name the extensions you have installed. See
  [In the extensions](docs/user/team.md#in-the-extensions).

### Changed

- `/admin update` no longer installs right away. If you have it in a script, use
  `update.auto-download`: the console has to look before it may confirm.
- The audit log says which versions were installed, which could not be and why, and
  what `update.auto-download` downloaded.
- An update whose jar says another version than its release is refused. It would have
  been offered again after every restart.
- Staff no longer read the notes the others wrote about them, neither in the menu
  nor with `/admin notes`, and nothing says whether there are any. Owners and
  operators are excepted. See [Staff notes](docs/user/modules/moderation.md#staff-notes).
- Two who change the same scheduled task: whoever saves second is told and sees how
  it is now, instead of taking back what the first one changed. That goes for two
  servers of a network, too. [Schedule](docs/user/modules/schedule.md#the-page-of-a-task)
- The same goes for the maintenance page: whoever still sees "off" while a colleague
  has switched it on is told, and the reason and message of the colleague stay.
- **Private messages work with nicks.** `/msg`, `/tell` and `/w` of the game reach
  a player by the nick. The `/msg` of another plugin, such as EssentialsX, is left
  alone.
- **Staff without `universaladmin.nick.see` read the nick everywhere**: in the
  answers of commands, the announcements to staff, the staff chat, reports,
  punishments, notes, backups and menus, also for entries from before the nick. They
  find the player by the nick, also after a ban or a kick. With the permission
  everything is as before, and the audit log keeps the real names.
- For them the page of a nick has no UUID, first join, playtime and respawn point,
  since the page of the account has the same. The account was last seen before the
  player came, also in a network.
- `/nick` and `/unnick` no longer tell whether somebody is here: a name of a player who
  is vanished or plays under a nick is refused like the one of a player who left.
- `/admin whitelist add` refuses the nick of somebody who has left. It put a stranger on
  the list, who has that name at Mojang.
- [What a nick does not hide](docs/user/modules/nick.md#what-a-nick-does-not-hide)
  now says so openly. The most important point: with your own skin
  (`/nick <name> own`) a client mod can read your real name.

### Fixed

- **After a death under a nick, commands could hit the wrong player.** The server
  remembered the nick when it had ended or somebody else wore it, so `/kick`, `/ban` and
  `/msg` by it reached whoever had it before. And if the player had left, a ban by the
  nick stored the nick as their real name. What other plugins read about somebody who
  is offline is the real name now, too.
- When the server stopped, the player list showed everybody with a nick under the real
  name for a moment. And whoever moved to another server of the network within seconds
  of joining could lose the nick there.
- Two changes to maintenance at the same moment, or on two servers of a network:
  the later one could take back the first one, for example switch maintenance off
  again by adding somebody to the list of allowed players. Now both count.
- The number of entities of a world counted vanished players, also for staff who do
  not see them.
- If a value of the chat protection cannot be saved, the message names the setting as
  the menu does, not with its path in `config.yml`.
- A database outage is really only two lines in the log now: the connection pool
  no longer adds stack traces and the misleading advice to shorten
  `maxLifetime`. What it says outside an outage is still there, see
  [When the database stops answering](docs/user/database.md#when-the-database-stops-answering).
- `/admin doctor` during an outage writes one line to the log for each run
  instead of a stack trace for each check.
- What an outage cuts off in the middle of writing belongs to those two lines as
  well, instead of a stack trace about "Connection is closed".
- "The database answers again, after ... seconds" counts from the first attempt
  that failed, not from the moment it gave up.
- The proxy plugins say why they cannot log in to the database, for example
  that the password is wrong, instead of "Connection is not available".
- Network: whoever reconnects or changes servers is there for the other servers.
  For up to five seconds they could be "no longer online", so that `/kick` or
  `/admin tp` did not find them. The same way somebody who had left could still
  be listed.
- If the server died at the end of a download, the next start could put the temporary
  file, `update-<number>.jar.tmp`, in the place of the old jar. One start later the
  plugin was gone, because the server loads no files with that name. Downloads are
  written to a place of their own now, and leftovers are removed at the start.
- With an empty `update-folder` in the server's settings, an update replaced the jar
  that was running. It is refused now, because the server does not install updates
  then.
- With another name in `update-folder`, the log still said `plugins/update/`.
- A jar that you put into the update folder yourself, under the name of the installed
  one, was overwritten by an update. It is left alone now, and the answer says what
  to do.
- A downloaded update that you deleted again was still taken for one that waits for
  the restart, and could not be downloaded again before that.
- Without a connection to GitHub, `/admin update` said "ConnectException". Now it says
  what that means, and the name of the error is in the log.
- With a second jar of the same plugin in the update folder, the server installed one
  now and the other one restart later. An update waits now until you have moved yours.
- A download that stalls ends after ten minutes instead of never, and files of an
  absurd size are not read into the memory.
- A version such as "3" is understood as 3.0.0. Before, any other version was taken for
  a newer one.
- Some labels in the forms for the chat protection and the planned clean-up were
  wider than their button, and the game moved them back and forth.
- In the form of a setting with a long default, such as **Never cleared**, the box for
  "back to the default" ran out of the window and pushed the text field after it. It
  shows only the beginning of the default now.
- The form for the level of a player starts with the level they have, as the ones for
  health, food and XP do.
- `/msg <real name>` answered with the nick and gave it away. For everybody
  without `universaladmin.nick.see` it now finds nobody.
- `/admin whitelist remove <name>` and `/admin maintenance deny <name>` took off the
  player with that nick, although somebody on the list is really called that.
- A nick also ends when the real owner of the name joins while its wearer is offline.
  They are told when they come back.
- The audit log has the nick in every entry about a nicked player again; it was missing
  for warnings, freezing, healing, notes and the whitelist.
- Staff who restored a backup for a nicked player were not told when it happened later.
- Behind a proxy, a ban or kick of a nicked player only took them off their server, and
  the proxy could send them to the lobby.
- `/msg` told whether a vanished player is online. It now finds nobody, unless you
  can see that player.
- `/admin ban <nick>` and many other commands answered staff who may not know with
  the real name, or answered the real name with the nick.
- The search of the punishment list found a nicked player by the real name.
- `/admin maintenance allow <nick>` put the nick on the list, and the player could not
  join. Now it is the account behind the nick, the same for `deny` and in the menu.
- The profile of a vanished player said "last seen" a moment ago to staff who
  cannot see them, and the hint about staff notes told them when that player joined.
- Whoever was banned or kicked under a nick could not be found by it afterwards.
- Whoever lost the permission for nicks while online kept the nick until they left,
  and could not end it themselves. It ends within two seconds now, as vanish and staff
  mode do.

### For extension developers

- A release with the file `needs-universaladmin-<version>.txt` is only installed with or
  after that UniversalAdmin. The version in your `plugin.yml` has to be that of the
  release. See [Writing an extension](docs/extensions/getting-started.md).
- `PlayerNames.shownTo`, `ActionContext.nameFor`, `Notification.personal` and a few
  more give every reader the right name, and `Whereabouts` says whether a player is
  online as far as the reader may know. A button on the profile
  (`PlayerMenuEntry`) needs that, too: `Bukkit.getPlayer` finds a nicked or vanished
  player for everybody. See
  [the example](docs/extensions/getting-started.md#10-example-the-right-name-for-every-reader).
- `GuiItem.playerHead(PlayerRef, ...)` is deprecated. Give it the viewer as the first
  parameter, because not everybody may see the same head.
- `Arguments.onlinePlayer` finds nobody by a nick that has ended, and `PlayerNames.of`
  has the real name of a nicked player who is offline, too.

## [2.5.1] - 2026-12-30

An important fix for everybody who changes lists in the menus.

### Fixed

- **Saving a form no longer deletes long lists.** If a list had more lines than
  its form shows, the form opened with an empty field, and "Save" stored the
  empty field. That happened with the usual list of allowed addresses in the
  chat protection already, and could happen with long lists in the settings and
  the text for maintenance. Planned announcements and commands with many lines
  opened empty, too.
- The form for the allowed addresses did not open with a list of more than 2000
  letters.

If links to sites such as minecraft.net or youtube.com count as advertising on
your server, the list was emptied this way:
`/admin settings reset chat.protection.advertising.allowed` brings the usual one
back. Addresses of your own have to be added again.

## [2.5.0] - 2026-12-30

There is a doctor in the house, and every menu says what it does.

### Added

- **Doctor.** `/admin doctor`, also a button on the Server page, says what is
  wrong with your server and what to do about it: database, modules,
  `config.yml`, login, disk space, plugins, network, updates, audit log and
  permissions. The worst comes first. It only looks, nothing is changed. See
  [Doctor](docs/user/doctor.md).
- It warns if anybody can join under any name, for example behind BungeeCord
  with an open port, and if nobody can join through your proxy.
- It finds typing mistakes in `config.yml`, such as a wrong `database.type`
  that silently starts an empty database.
- It notices a database that answers but cannot save anything.
- Whoever may use the doctor is told after joining if something is seriously
  wrong, once per start of the server.
- `/admin doctor report` writes a text file for an issue on GitHub, without
  passwords, addresses or the names of servers and players. Nothing is
  uploaded.
- New permission `universaladmin.doctor`. **The staff ranks** admin and owner
  have it on a new server. **After an update they do not** until you set
  `ranks.rights-version: "2.5"` in `config.yml` and restart; `/admin ranks`
  reminds you. See [Give more, or less](docs/user/team.md#give-more-or-less).
- **Every punishment has a number** that players see on the ban screen, for
  example for an appeal. `/admin punishment <number>` shows everything about it,
  and staff can add notes and links to it. See
  [Punishment numbers](docs/user/modules/moderation.md#punishment-numbers).
- `/admin punishment <number> lift` and the button in the menu lift exactly this
  punishment. If another ban or mute stays in force, the answer names it.
- Your own line at the end of the ban screen, for example where to appeal:
  `moderation.ban-screen.extra-line`, on the proxies `messages.extra-line`.
- **Warnings wait for players who are offline**: they read them a moment after
  they are back and play, once, on whichever server of the network they join.
  This applies to warnings given after the update. `notices.wait-for` (90 days)
  sets how long they wait, `0s` switches it off. See
  [Warnings for somebody who is offline](docs/user/modules/moderation.md#warnings-for-somebody-who-is-offline).
- What came of a report waits for a reporter who was offline, too.
- Staff see on the page of a warning, in `/history` and with
  `/admin punishment <number>` whether the player has seen or confirmed it.
- **Everybody on the staff chooses which alerts they get**: `/admin alerts`, for
  example reports, punishments, performance, updates or scheduled tasks.
  Everything stays on until you switch it off. See
  [Alerts for staff](docs/user/alerts.md).
- A server without a proxy shows maintenance in the server list: the message
  you have set for it, and "Maintenance" instead of the player count. Off with
  `maintenance.show-in-server-list: false`. See
  [Maintenance mode](docs/user/modules/server.md#maintenance-mode).
- **Punishments are found again**: one list with a filter and a search for a
  player, a reason or a number, back to the very first one. See
  [The punishment list](docs/user/modules/moderation.md#the-punishment-list).
- The audit log goes back to its first entry, too, with one filter for who, whom,
  what and when.
- **Reports**: write comments for each other, give a report to somebody or put it
  back. The page of a report shows what is in force against the player, and
  after closing one the next open report comes. See
  [For staff](docs/user/modules/reports.md#for-staff).
- **Entities**: where the most of them are, a click takes you there, and items,
  monsters, animals and empty minecarts can be cleared separately. The staff
  ranks admin and owner may teleport there from `ranks.rights-version: "2.5"`
  on. See [Entities](docs/user/modules/performance.md#entities).
- **Try a text** on the chat protection page says what would happen to it,
  without anybody being punished.
- Restart now or in 1, 5 or 10 minutes, with a reason players can read below the
  countdown. The form says when your server has no restart script and would
  stay off.
- The audit log can record commands of the game that hand out power or things,
  such as `/op`, `/give` or `/gamemode`, when staff type them:
  `audit.staff-commands`, on for a new server, off after an update.
- The main menu searches for a player, and **Staff & rights** there says what each
  rank may do and how to give it.
- **New official extensions**, to download from GitHub:
  [Vault](docs/extensions/vault.md) (a player's money and group on the profile, and changing it),
  [MiniMOTD](docs/extensions/minimotd.md) (your own maintenance text in the server list),
  [CoreProtect](docs/extensions/coreprotect.md) (who broke or took what, and rollbacks with a preview) and
  [WorldGuard](docs/extensions/worldguard.md) (regions in the menu, and why somebody cannot build there).

### Changed

- **Every menu was reworked.** A button keeps its place, and if it does not work
  right now it is grey and says why. What is on says so and glints. Numbers and
  states are in the name of a button, what a click does is below it, and an
  empty page says what would be there.
- **One form punishes**: kind, reason and duration together, nothing chosen
  beforehand. What does not fit is said in the form, and what you typed stays.
- The profile and the page of a report have what you need first: what is in
  force, punish, help, go there.
- Clicks with a big effect ask first and say what will happen. Many others can
  be taken back with **[Undo]** in the chat.
- Settings are sorted by topic and have names instead of paths. What waits for a
  restart is listed.
- A report about yourself has to be handled by somebody else. Owners and
  operators are excepted.
- The IP address of a player is one click further, no longer on the profile for
  everybody who looks over your shoulder.
- One permission of a module is enough for its page in the main menu, which then
  shows that part only.
- A performance alert that nobody receives is written to the console.

### Fixed

- MySQL/MariaDB: a ban, mute, note or report with an emoji - or, on many
  servers, any Cyrillic or Polish letter - in its text was refused by the
  database and not saved. UniversalAdmin's tables now store every character,
  whatever the database is set to. The first start converts existing tables
  once; in a network the other servers can keep running. If your log says that a
  table could not be converted, see
  [Every character](docs/user/database.md#every-character).
- UniversalAdmin could not log in to a MySQL 8 server with its usual settings
  at all, and switched itself off: neither with the login method of MySQL 8
  (`caching_sha2_password`) nor with the one from before
  (`mysql_native_password`), with and without SSL. It has been like that since
  the first version: the database driver in the plugin did not find its own
  login methods. The same went for MariaDB users with `ed25519`. All of them
  work now. A user you changed to `mysql_native_password` because of this can
  stay as it is.
- MySQL 8 with `ssl: false`: a database on the same machine works on its own.
  For one on another machine the log says what to do: `ssl: true`, or the new
  option `database.trust-server-key`. The same goes for the proxy plugins, and
  the import from LiteBans and AdvancedBan has its own message. See
  [MySQL 8 without SSL](docs/user/database.md#mysql-8-without-ssl).
- Paper 26.4 behind BungeeCord: UniversalAdmin took the server for one without a
  proxy and moved nobody any more - no `/admin send`, `tp` or `tphere` to another
  server. That Paper version moves the settings of `spigot.yml` into
  `config/paper-global.yml`, where nobody looked. Servers behind Velocity were
  not affected.
- Paper 26.4: a restart script with a name of its own was not found, for the same
  reason, so the menu and the schedule said that a restart only stops the server.
- A database outage is one warning with the reason and one line when it is
  over, instead of a stack trace from every module.
- MySQL/MariaDB: during an outage a command says after about 10 seconds that it
  did not work, not after 30.
- Network: `/kick`, `/admin tp`, `tphere`, `send` and `find` work right after a
  player changed servers, and nobody is reported as kicked who had already
  left.
- A wrong link or a broken tag in a text could replace a whole ban, kick,
  maintenance or whitelist screen with an error.
- Staff mode: the action bar and the tools mean the player your crosshair is
  on. With somebody standing further behind, they could name, and freeze, the
  wrong one.
- Staff mode: whoever left the server while flying, a moment after a teleport,
  could fall to their death when they came back.
- Vanished players are no longer counted or named in the server list, not even
  in the seconds after they leave.
- The Server, Performance and Worlds pages and their commands counted vanished
  staff for everybody, and so did the answers to an announcement and to clearing
  the chat. Whoever may not see them gets the number without them.
- A staff member without `universaladmin.nick.see` who opened a player by the
  real name could see in the menu that this player is online under a nick.
- The text for network maintenance stays when MiniMOTD runs on the Velocity or
  BungeeCord proxy.
- Player heads in menus and in staff mode no longer ask Mojang for a skin with
  every refresh, which also filled the log on servers in offline mode.
- `/staff` right after joining on a slow database said staff mode was "still
  switching"; now it says that your inventory is still being checked. The same
  goes for `/admin staff recover`.
- A button of an extension that fails no longer takes the whole profile or main
  menu away. It is grey, and the reason is in the log once.
- Icons no longer show the game's own lines, such as "6 Attack Damage", and
  titles can be read on the chest.
- Forms had two **Cancel** buttons.
- Removing a kind of entity keeps minecarts and boats with anybody in them, for
  example a villager, not only those with a monster. It also keeps whatever
  wears a saddle or a harness, such as pigs, striders and happy ghasts.
- With many extensions the last buttons of the main menu, Settings among them,
  were missing. Every group has its row now, and the rest is behind "More".
- A page on which somebody may do nothing was empty from top to bottom. It says
  so now.
- Whoever lost a permission could go on with the page or the inventory they had
  open. It closes now, and says why.
- Two staff on the same page: a click on "off" switched a setting, a game rule or
  a player's flying on again if somebody else had been faster. Now nothing
  happens, and the page shows how it is.
- Two staff who edited the list of players allowed during maintenance at the
  same time: the later save dropped the names of the earlier one.
- The punishment list showed the address of imported IP bans to staff without
  `universaladmin.players.ip`.

### For extension developers

- `ModuleContext#registerHealthCheck`: your extension adds its own line to
  `/admin doctor`, see
  [Writing an extension](docs/extensions/getting-started.md#8-example-a-line-in-admin-doctor).
- `ModuleContext#registerAlert`: what your extension tells staff gets a switch in
  `/admin alerts`, see
  [the example](docs/extensions/getting-started.md#9-example-an-alert-with-a-switch).
  `UniversalAdmin#alerts` (`StaffAlerts`) answers who gets which alert.
- Menus of extensions get the new look without a change: wrapped lines, readable
  titles, icons without the game's lines. New for them: `GuiButton#unavailable`
  (grey, with the reason), `GuiSwitch` (on and off), `ConfirmationDialog.ask`,
  `AbstractGuiPage#nothingHere` and `AbstractListGuiPage#emptyItem`,
  `GuiRows#label`, `GuiLore`, `PlayerMenuEntry#detailedIcon` for a number that is
  looked up, `GuiClickContext#canGoBack`, a `GuiItem#playerHead` for a
  `PlayerRef`, and `ModuleDescriptor.Builder#menuForAnyOf`. The rules behind it
  are in
  [ADR 0037](docs/architecture/decisions/0037-menus-that-answer.md).
- `SettingsService#waitingForRestart`: the settings that were changed but only
  apply after a restart.
- `ComponentMessages#renderScreen` for texts on a disconnect screen,
  `AbstractListGuiPage#render(item, viewer)` for a list that does not show
  everybody the same, `AuditDetails.NUMBER` for a number behind the sentence of
  an audit entry, and `NetworkService#locate` for where a player of the network
  is right now.

## [2.4.0] - 2026-12-29

The server looks after itself at four in the morning.

### Added

- **Schedule.** Announcements, restart and stop with a countdown, maintenance,
  clearing the chat, clean-ups, world settings and console commands at fixed
  times: every few minutes, daily, on certain weekdays or once. Planned in
  `/admin` → **Schedule** without cron syntax, with ready-made tasks to begin
  with, such as the restart every night. See
  [Schedule](docs/user/modules/schedule.md).
- **A restart is on time**: the warnings come before it, as many and as early
  as you like. When the countdown begins, staff can skip this one restart or
  postpone it by 30 minutes or an hour with a click in the chat. No task
  restarts a server that has only just started.
- The page of a task shows its last ten runs with the reason if one failed or
  was left out, and staff are told when a task fails.
- `/admin schedule` lists the tasks and runs, skips, postpones and switches
  them, also from the console.
- In a network a task runs on one server or on every server. Tasks for other
  servers take `universaladmin.schedule.network`, which nobody has by default.
  Servers that share a MySQL database **without** network mode all run every
  task; the menu says so.
- New permissions `universaladmin.schedule.view`, `.manage`, `.commands` and
  `.network`. Planning something also takes the permission for doing it by
  hand. Console commands are off until you set `schedule.console-commands` in
  `config.yml`.
- **The staff ranks** cover the schedule: moderators see it, admins plan tasks,
  owners also plan console commands and tasks for other servers. **After an
  update they do not have these permissions** until you set
  `ranks.rights-version: "2.4"` in `config.yml` and restart; `/admin ranks`
  reminds you. See
  [Give more, or less](docs/user/team.md#give-more-or-less).
- `%universaladmin_rank%` with the Placeholders extension 2.1: the staff rank in
  the tab list and the chat.
- `moderation.freeze.allowed-commands`: commands a frozen player can still use,
  e.g. to answer staff. Empty by default.

### Changed

- Clearing entities keeps monsters in boats and minecarts, zombie villagers
  that are being cured and items nobody can pick up. If monsters are among them
  that would never despawn, such as those holding something they picked up, the
  confirmation says how many.
- The countdown to a restart or shutdown goes by the clock: on a slow server a
  minute is still a minute.
- The audit log shows long texts on several lines and prints the whole text in
  the chat with a click.
- curseforge.com is allowed by the advertising rule on new servers.

### Fixed

- Whoever reported a nicked player learned the real name when the report was
  closed. The message quotes the reason they wrote now, not the name.
- `/nick list` and the nick menu no longer show nicked staff who are vanished to
  those who may not see them.
- `/admin import` leaves a vanilla ban whose end cannot be read on the server's
  own list instead of turning it into a permanent ban.
- In a network without `network.server-name`, a server keeps the name the proxy
  told it after a restart, before the first player joins.

### For extension developers

- `ModuleContext#registerTaskKind`: your plugin offers a kind of scheduled task
  (`TaskKind`), with its own form, checks and countdown. The example extension
  has one.
- `StaffRanks` says who has which staff rank.
- `NetworkService#serverNameKnown`: whether this server already knows what it is
  called in the network.

## [2.3.0] - 2026-12-29

Nobody bans the boss.

### Added

- **Staff ranks.** Helper, moderator, admin and owner - one permission each,
  and it brings the usual rights along:
  `/lp user Mia permission set uarank.moderator`. Nobody has a rank until you
  give one, and an update changes nobody's permissions. Give **yourself**
  `uarank.owner` first. See [Setting up your team](docs/user/team.md).
- **Nobody can act against somebody of a higher rank or the same one**, also
  while they are offline: punishments, notes, inventories, gamemode, nickname,
  sending them to another server - in menus, commands, templates and from
  Discord. In a network the highest rank on any server counts.
- What a higher rank decided stays: their punishments cannot be lifted and
  their notes not deleted. An IP ban is refused if somebody of a higher rank or
  the same one plays from that address.
- **Operators can be protected from everybody who is not one**
  (`ranks.protect-operators`). On for a new server; **after an update it is
  off** until you switch it on in `config.yml`. We recommend it - if you are not
  an operator yourself, take `uarank.owner` before.
- `/admin ranks` and `/admin` → **Ranks** show who has which rank since when,
  how to give one, and say it when something looks wrong, such as an owner who
  counts as an admin. `/admin ranks forget <player>` removes somebody who lost
  their rank while offline. New permissions `universaladmin.ranks.view` and
  `.forget`.
- `universaladmin.chat.protection.view` and `.violations`: look at the rules of
  the chat protection, or only at who broke them, without being able to change
  anything. `universaladmin.chat.protection.manage` includes both.

### Changed

- A button that would be refused is grey and says why, instead of refusing
  after the click.
- Deleting a staff note keeps its text in the audit log.
- `/admin settings get` and `list` say when a setting can only be seen in
  `config.yml`, instead of showing stars.
- Putting a setting back to its default writes the default into `config.yml`
  instead of removing the line.
- Chat protection: greetings, a thank-you and countdowns are no spam any more,
  and adverts can be reported to staff with `/msg`. On signs, in books and in
  item names only what the player added counts.
- Punishments the chat protection gives on its own respect ranks: nobody with a
  rank is punished, and staff read that it would have happened.
- With `chat.protection.keep-violations: 0s` the text of a message is not
  passed on to the other servers of a network either.

### Fixed

- Leaving staff mode in the air, or flight switched off by staff, no longer
  ends in a deadly fall. That also counts for whoever loses the connection
  while flying in staff mode and comes back.
- "Last seen" of players who are online when the server stops is the time it
  stopped, not when they joined.
- The number of players in the main menu no longer gives vanished staff away to
  those who may not see them.
- "Das tat weh.au", "where are you from.uk?" or four plain numbers are no longer
  taken for an address.
- Looking for blocked words stops after about 50 ms, whatever the word list.
- A message that breaks several rules is punished once, and the same text again
  within five seconds counts once.
- "Offline Players" no longer lists players who are online, unless you search
  for one.
- The button of a waiting restore says what it waits for: a respawn, the end of
  staff mode, or the next join.
- The nick switch in the main menu says that a click lets you choose a nick, and
  two mute options have names in the settings menu.

### For extension developers

- `ActorType#AUTOMATIC` and `Actor#automatic`: a rule that acts on its own. It
  has every permission, but action guards are asked about it.
- `StatusToggle#hint`: what a click on your switch does, if it does not just
  switch it on or off.
- `ActionGuard#checkUndo` is asked about whoever issued what is being lifted or
  deleted; `ActionExecutor#undoObjection` asks it from an action of your own.
- `GuiButton#against` and `#undoing` grey a button out with the reason if the
  action would be refused; `PlayerMenuEntry#action` does it for an entry on the
  player's profile.
- `PermissionDefinition#includes`: permissions that come with another one.

## [2.2.0] - 2026-12-29

The chat keeps itself clean.

### Added

- **Chat protection** against advertising, blocked words, too many and
  repeated messages, stretched letters and shouting - in the chat, `/msg` and
  `/me`, on signs, in books and item names. Each rule can be switched, tuned
  and tested (`/admin filter test <text>`) in `/admin` → **Chat** → **Chat
  protection**.
- Whoever keeps breaking a rule can be punished with a punishment template, step
  by step (off by default). The violations of a player are on their profile.
- Your own words and regular expressions go into `blocked-words.txt`. A slow
  expression cannot hold up the server, and staff are told when one is
  switched off.
- **On a server that is updated it is switched off** until you turn it on with
  `/admin filter on` or in the menu; a new server starts with it. See
  [Chat protection](docs/user/modules/chat.md#chat-protection).

### Fixed

- A menu you have already closed no longer opens again when its action or a
  search finishes later, e.g. because the database is slow. It also no longer
  replaces another menu or a chest opened in the meantime.

### For extension developers

- `PlayerStatus#muteBlocksCommand` and `#muteBlocksWriting` tell what a mute
  already stops.
- `GuiActions#ifStillThere` runs something only if the player is still on the
  page they were on; `GuiActions#runAndReport` does that on its own now.

## [2.1.0] - 2026-12-29

What a player lost can be given back.

### Added

- **Inventory backups.** What players carry is saved when they die, leave,
  join or change worlds, and before staff clear an inventory or enter staff
  mode: inventory, armor, offhand, ender chest and experience. An unchanged
  inventory is not stored again, and old backups are cleaned up on their own.
- Give it back from the player's profile or with
  `/admin restore <player> death`: everything, only the ender chest, only the
  experience, or single items. What the player carried until then is backed up
  first, so a wrong restore can be undone.
- Works for offline players: the restore waits until they join and can be
  cancelled until then. It survives a crash and arrives once; if it cannot be
  done, staff are told and it is tried again at the next join.
- What was already given back is marked, and giving it a second time asks
  first.
- `/admin backup <player>` takes a backup by hand, `/admin backups <player>`
  (`/invbackups`) lists them. New permissions `universaladmin.backups.view`,
  `.create`, `.restore`, `.take` and `.teleport`; new settings under `backups`
  in `config.yml`, including how many are kept, for how long and up to which
  size (50 MB per player). See
  [Inventory backups](docs/user/modules/backups.md).

### Fixed

- The staff mode teleport tools say so when the Players module is switched
  off.
- A failed action names its cause in the server log.
- `/admin update` no longer shows up as "installed an update" in the audit log
  when everything was up to date; the entry names what was installed.
- The page of a report offers every button of the reported player's profile -
  with all modules on, notes, alts or the inventory were missing - and no
  longer "Online on ?" for somebody who is on this server. Their head opens
  the profile.
- "Frozen Players" lists who is frozen now, not every freeze there ever was.
- "Back" on a list of choices (weather, time, effects, punishment templates,
  settings, ...) leads to the page it was opened from instead of skipping it.
- In a network the profile shows when somebody first joined any server, like
  the player list does - not only this one.
- A wrong duration or number in a form is named instead of "Something went
  wrong", and the punishment form comes back with what was typed.

### For extension developers

- `ActionGuard` (`ModuleContext#registerGuard`) decides who may act against
  whom, for example for staff ranks. It is asked for every action against a
  player, from menus, commands, templates and Discord, including the live
  inventory editors.
- The `InventoryBackups` service backs up an inventory before your plugin
  empties it; `PlayerStatus#ownInventory` tells whether a player carries their
  own items or staff tools.

## [2.0.0] - 2026-12-29

A look at every corner. Each module was gone through line by line for bugs,
and what turned up is fixed here - over 60 of them, several of which could
cost items, settings or a ban.

**2.0.0 follows 1.10.0 and is compatible with it**: nothing to change in
your configuration, permissions or extensions. The number is new only
because 1.10 reads like a step back from 1.9.

### Upgrading

- **Run `/admin update` once.** Versions up to 1.10.0 do not install a new
  major version on their own, they only tell you about it. From 2.0.0 on, a
  major version without breaking changes installs itself like any other.
- The servers of a network can be updated one after another, in any order.
- If you wrote your own text for `commands.audit.entry` or
  `commands.audit.entry-failed` in `lang/<locale>.yml`, remove `{1}` from it:
  the sentence in `{3}` now names who did it.
- A mute now also stops private messages and writing on signs, in books and
  on items. To keep it to the chat, set `moderation.mute.blocked-commands`
  to an empty list and `moderation.mute.block-writing` to `false`.
- While the database gives no answer, players are asked to try again in a
  moment instead of being let in without a ban check. Set
  `database.when-login-check-fails` to `allow` if you prefer it open.

### Added

- **Minecraft 26.4 and 26.4.1.** Supported are 1.21.7 to 1.21.11 and 26.1.1
  to 26.4.1, with the same jar.
- **A mute has no way around it any more**: it also covers commands others
  read (`/me`, `/msg`, `/tell`, ...) and text on signs, in books and on
  renamed items.
- **A copy of your data before every update.** When a new version starts for
  the first time, the settings and the SQLite database are copied to
  `plugins/UniversalAdmin/backups/` first; the newest five copies are kept
  (`update.backups`). [How to go
  back](docs/user/database.md#going-back-to-an-earlier-version).
- In a network, the player who filed a report is told the outcome on
  whichever server they are.
- The audit log filter lists every module, including extensions, and finds
  players known only from another server.

### Changed

- An IP ban disconnects everyone playing from that address, except whoever
  issued it. `/checkban` and the alt list show IP bans.
- Vanish, godmode and staff mode end when a player loses the permission for
  them, within two seconds; a nick ends at the next login.
- Staff-mode inventories are kept per server in a network.
- `/admin audit` and `/admin settings get` answer in your language; restart
  countdowns, chat lock announcements and network alerts reach every player
  in theirs.
- Clearing entities spares ridden mobs, leashed boats, everything that
  carries items, NPCs, and - for "all types" - displays, markers and end
  crystals.
- Enabling maintenance again keeps the last reason and message unless you
  enter new ones.

### Fixed

**Items and data**

- A mistake in `config.yml` no longer replaces the file with defaults.
  UniversalAdmin names the line and runs with the last working settings
  until it is fixed.
- Changing a setting in-game no longer undoes edits in `config.yml` that
  were not reloaded yet, and a change that cannot be saved is reported.
- Staff mode no longer loses or duplicates items when you leave, die, or
  your inventory changes while switching.
- Editing a player's inventory or ender chest no longer duplicates or loses
  items when the player or a second staff member changes it at the same time.
- The last audit entries and inventory saves before a shutdown are no longer
  lost, and long texts or unusual values no longer cost an audit entry or
  make a page unreadable.
- Clearing an inventory also clears the cursor item and the crafting grid.

**Moderation**

- A short database error during a login no longer lets banned players in, and
  a slow database no longer holds up the chat.
- With the audit log switched off, mutes take effect at once on signs, in
  commands and in voice chat, and extensions such as Discord hear about
  every action.
- Frozen players can no longer use vehicles, portals, entities or attacks,
  drop items or swap hands.
- Logging in twice with the same account no longer clears freeze, vanish or
  nick.
- Vanished players are no longer revealed by death or advancement messages,
  by network commands, or in the player list and profile of staff who may
  not see them.
  They no longer pick up arrows, and mobs already chasing them give up.
- Imported IPv6 bans now match at login, including ones imported earlier.
- Unban and unmute no longer report success for punishments that had already
  ended.
- Ban, kick and maintenance texts with old colour codes (`§c`) keep players
  out again, on the proxies too.
- Staff-mode tools check the permission for what they open and say when
  something is refused.

**Chat, reports and whitelist**

- Chat lock and slow mode cover `/me`, and rejoining no longer resets slow
  mode.
- Two reports at the same moment no longer get around the cooldown, and a
  closed report cannot be reopened by a late claim.
- Whitelisted players who never joined are listed and can be removed by name.
- A whitelist entry that could not be saved no longer leaves the player
  whitelisted without an end, and several network whitelist changes at the
  same moment no longer overwrite each other.

**Players, worlds and server**

- Teleports work for players carrying passengers and always say whether they
  succeeded.
- Heal, feed, effects and health are refused for dead players.
- World border and game rule values are checked; a typo no longer sets a rule
  to 0 or false. The old spelling (`keepInventory`) works on every version.
- World commands accept names with spaces; menus page through more than 36
  worlds.
- Performance alerts keep to their cooldown when a value swings around the
  threshold.

**Menus**

- Glass panes and the icon of the inventory editor's header can no longer be
  taken out, and a double click no longer presses a button on the next page.
- Long texts typed into a dialog are no longer dropped after a few minutes.
- Ids from 1000 on are shown without a separator, so they can be used in
  commands.

**Networks, proxies and extensions**

- Network mode no longer repeats old messages after a restart, works with
  servers whose clocks differ, and recognises the proxy when worlds are kept
  in another folder.
- Sending and fetching players works for nicked players and refuses servers
  that are offline.
- BungeeCord: players are no longer refused because of an earlier,
  unfinished login. Both proxies: an invalid date format no longer switches
  off the ban check.
- An extension that does not fit the installed version no longer affects
  other extensions, the main menu or `/admin update`.
- `update.check-for-updates` and `network.list-other-servers` take effect
  without a restart.
- A clear message when the database refuses an encrypted connection.
- The jar no longer contains a second copy of the SLF4J logging library,
  which an extension could pick up instead of the server's.
- An update without a published checksum is refused instead of being
  installed unchecked.

### Removed

- The setting `gui.page-size`, which had no effect.

### For extension developers

- The API is 2.0 now and has the version of UniversalAdmin from here on.
  Nothing was removed; extensions built for 1.x keep running.
- `UniversalAdminProvider.supports("2.1")` tells whether the running
  UniversalAdmin has an API version. Comparing `API_VERSION` never worked:
  the compiler copies the constant into the extension.
- Audit listeners are also told about events that are not stored (audit log
  switched off, or saving failed); their id is `null`.

## [1.10.0] - 2026-12-06

Everyone in their own language.

### Added

- **Language per player**: menus, command replies, notifications and what a
  punishment tells its target now come in the language of each player's
  game, if UniversalAdmin has texts in it - en_US, de_DE, or any
  `lang/<locale>.yml` of your own. Everyone else, broadcasts and the console
  keep `general.language`. A German admin and an English moderator each read
  UniversalAdmin in their language at the same time. Off with
  `general.per-player-language: false`. See
  [ADR 0029](docs/architecture/decisions/0029-language-per-player.md).
- Staff notifications - punishments, reports, alts, notes, performance
  alerts, updates - and the staff chat are built for each recipient in their
  language.

### Changed

- The first-join hint no longer offers to switch the server's language when
  the staff member already gets UniversalAdmin in theirs.

### For extension developers

- API 1.9: `LocaleScope` (`current`, `run`, `call`, `wrap`),
  `MessageService#localeOf(player)` and `#get(player, key, args)`,
  `Notification#localized(Supplier)`, `CommandInvocation#locale()`.
  Menu pages, clicks, forms and commands of extensions get the viewer's or
  sender's language without a change.

## [1.9.1] - 2026-12-06

### Fixed

- **Staff could not see vanished players** if they were online when the
  player vanished, although they had `universaladmin.bypass.vanish` - only
  staff who joined later saw them. Reported with a detailed analysis in
  [#20](https://github.com/universaladmin-mc/UniversalAdmin/issues/20).
  Giving or taking the permission (e.g. in LuckPerms) now also counts
  within two seconds, without rejoining.
- **Nicks did not work on servers without extensions**: the nick table was
  only created when an extension was installed, so `/nick` failed with
  "no such table: ua_nicks". A migration registered after start-up now runs
  right away.

## [1.9.0] - 2026-11-01

The second half of the menu overhaul, and a look over everything else:
compatibility, migrations and how easy UniversalAdmin is to use.

### Added

- **Server, worlds and performance as hubs**, like the player profile: what
  you see in a light blue row, what you do in rows behind coloured labels -
  green harmless, orange with an effect on players, red dangerous.
- **Live values**: the main menu, server, worlds, a world and performance
  update once a second while open.
- **Traffic lights** on the performance page: TPS, MSPT and memory in green,
  yellow or red, measured against your alert thresholds.
- **A world's settings show their value**: time (as a clock), weather,
  difficulty, spawn and world border show what they are now and change on a
  click.
- **The audit log reads in the server's language**: "Ban - Admin banned
  Notch for 7d: Griefing" instead of `core:moderation.ban` and an English
  sentence. See [ADR 0028](docs/architecture/decisions/0028-audit-log-in-the-servers-language.md).
- **Minecraft's names in your game's language**: game modes, difficulties,
  effects and entities ("Überlebensmodus", "Eile") instead of `SURVIVAL`,
  `SPEED`.
- **New options reach your config.yml**: an update writes options it brings
  into your existing file with their explanation; the console lists them.
- **A hint for staff on their first join**: `/admin` opens the menu - and if
  your game runs in a language UniversalAdmin ships that the server does not
  use, one click switches it.

### Fixed

- Heal, feed, extinguish, clear effects and the flight, glow, gravity and
  collision switches wrote their raw input into the audit log
  (`PlayerTargetInput[targetId=...]`).
- The used deprecated `getBedSpawnLocation` and effect `getName` are
  replaced.

### For extension developers

- API 1.8: `GuiRows`, `GuiButton#display`, `GuiPage#live()`,
  `ActionDefinition.Builder#auditArgs`, `Migration#namespace()` (your own
  numbering in `ua_extension_migrations`), `MessageService#get(locale, ...)`.
  Everything has a default; extensions built against API 1.7 keep working.
- `./gradlew build` checks the jar against the Paper API of 1.21.7, 1.21.11
  and the version compiled against (`binaryCompatibility`).

## [1.8.0] - 2026-10-28

The menus got a new look: a frame in every module's colour, glass panes
that always mean the same, and hubs instead of long lists of buttons. See
[ADR 0027](docs/architecture/decisions/0027-menu-design-system.md).

### Added

- **Main menu as a dashboard:** players online, open reports, TPS,
  maintenance and the network at a glance, the modules in three groups,
  and a "My status" row to switch vanish, staff mode, godmode, staff chat
  and your nick on and off.
- **Status line:** staff see what they have switched on in the action bar,
  e.g. `Vanish · Godmode · Nick Notch`, while something is on. In staff
  mode the target display keeps the action bar. Off with
  `gui.status-line: false`.
- **A player's profile is the place for everything about them:** who,
  where, playtime and condition on the left, then rows to moderate (warn,
  temp mute, kick, temp ban, freeze/unfreeze right there), view (inventory,
  ender chest, effects, history, reports, notes, alts), help (teleport,
  bring, heal, feed, flight, all actions) and more. The previous and next
  online player are one click away, the UUID can be copied.
- **Player lists as tabs:** the Players button opens the online players;
  Online, Offline and Recently seen switch in the header.
- **A freeze is visible:** the frozen player sees a title until they are
  free (`moderation.freeze.show-title`), and staff who may freeze see a
  marker above their head with who froze them and for how long
  (`moderation.freeze.staff-marker`).
- **Settings with readable names and descriptions** in English and German;
  the config path is still shown below.

### Changed

- Every page has the same frame: the header in the module's colour with
  back, main menu, the page's icon, refresh and close; tools and paging at
  the bottom; empty slots are black. Glass colours mean the same on every
  page - green on/confirm, red off/danger, orange warning, white "nothing
  here".
- Switching pages no longer closes and reopens the inventory - no flicker,
  the mouse stays where it is.
- Confirmations have a frame in the colour of what is at stake: red for a
  ban, orange for a kick or mute.

### For extension developers

- API 1.7: `GuiGlass`, `MenuGroup`, `GuiWindow`, `GuiStyle`,
  `StatusToggle`/`StatusToggleRegistry`/`ActionStatusToggle`,
  `PlayerMenuGroup`, `PlayerMenuEntry#group()`, `GuiClickContext#page()`,
  `ModuleDescriptor#menuGroup`/`#color`. Everything has a default -
  extensions built against API 1.6 keep working unchanged.

## [1.7.2] - 2026-10-28

### Fixed

- **Godmode showed as "on" after every join** on Paper 26, and the first
  click only switched it off. 1.7.1 read the player's invulnerability, which
  Paper also reports for the few seconds of protection after joining or a
  hit. Godmode is now kept as a mark in the player's data. A player with
  the godmode permission who still has godmode from an older version is
  recognised a few seconds after joining, once that protection is over.

## [1.7.1] - 2026-10-28

### Fixed

- **Corrected texts now reach every server.** `lang/<locale>.yml` holds only
  your own texts; every other text comes from the plugin and follows its
  updates. Up to 1.7.0 the whole built-in file was copied there once and hid
  every later correction - such a copy is cleaned once (your changes stay,
  the original is kept as `lang/<locale>.yml.before-1.7.1`). Every built-in
  text is in `lang/reference/` to copy from. See
  [ADR 0026](docs/architecture/decisions/0026-language-files-hold-only-overrides.md).
- **Godmode after a restart:** a player who still had godmode on when the
  server restarted stayed invulnerable while the menu said "off", and needed
  two clicks to turn it off. Godmode now follows the player's real
  invulnerability.
- **Empty lists** show a white "Nothing here." instead of a grey pane that
  looked like filling.

## [1.7.0] - 2026-10-28

Staff can play incognito now.

### Added

- **Nick system**, a new built-in module: `/nick Notch` shows you as Notch,
  with Notch's skin, in the chat, the tab list, above your head, in join,
  quit and death messages and to other plugins. Name and skin can be chosen
  separately (`/nick Bob Notch`), or both at random (`/nick random`);
  `/unnick` ends it, also from the new **Nick** menu. Names of players who
  have played here, of online players and of other nicks are refused. Staff
  with `universaladmin.nick.see` see the real name in the player list, on
  the profile and in `/nick list`; punishments, notes, reports and the
  audit log keep the real identity, and actions a nicked staff member takes
  run under their real name. A nick survives rejoining
  (`nick.restore-on-rejoin`) and follows its player through a network. See
  [docs/user/modules/nick.md](docs/user/modules/nick.md) and
  [ADR 0025](docs/architecture/decisions/0025-nick-system.md).
- **UniversalAdmin TAB**, an official extension for TAB: nicked players are
  shown in an ordinary TAB group, vanished staff and players in staff mode
  get a marker. Its own repository:
  [universaladmin-mc/universaladmin-tab](https://github.com/universaladmin-mc/universaladmin-tab).
- **Extension API 1.6**: the `Nicks` service (`dev.universaladmin.status`),
  `PlayerNames.real(...)` and `PlayerNames.revealedTo(...)`.
- Vanish sets the `vanished` player metadata vanish plugins share, so TAB,
  map plugins and others recognise UniversalAdmin's vanish.

### Fixed

- On Java 21 the update check and the anonymous statistics did not start
  ("No implementation of the random number generator algorithm").
- A player who left while vanished came back invisible when
  `moderation.vanish.restore-on-reconnect` was off.

## [1.6.0] - 2026-10-28

Updates install themselves, the project has a home of its own - and a new
look.

### Added

- **Automatic updates**: a new release (of UniversalAdmin or of an
  installed official extension) is downloaded, checked against its SHA-256
  checksum and installed on the next restart. Only within the same major
  version - a major update waits for `/admin update`. Switch it off with
  `update.auto-download: false`. Staff with `universaladmin.update.notify`
  get a notice on join; the console logs it on every check. See
  [docs/user/configuration.md](docs/user/configuration.md) and
  [ADR 0024](docs/architecture/decisions/0024-updates-and-repositories.md).
- `/admin update` installs every available update at once - the plugin and
  the extensions, a major update too.
- **The proxy plugins** (Velocity, BungeeCord) check for updates as well and
  log a notice (`update-check.enabled` in their `config.yml`). They never
  download anything.
- **Documentation website**:
  [universaladmin-mc.github.io/UniversalAdmin](https://universaladmin-mc.github.io/UniversalAdmin/),
  built from `docs/` whenever it changes on `main`.
- **New logos** for UniversalAdmin, its extensions and the proxy plugins.
- API 1.5: `ExtensionManager#updatesFrom(Plugin, String, String)` - an
  extension names the GitHub repository it is released from, and
  UniversalAdmin keeps it up to date too.

### Changed

- **The project moved** to the GitHub organization
  [universaladmin-mc](https://github.com/universaladmin-mc). Old links to
  `nicki41/UniversalAdmin` redirect. JitPack coordinates are now
  `com.github.universaladmin-mc.UniversalAdmin`.
- **The official extensions have repositories of their own**
  ([Discord](https://github.com/universaladmin-mc/universaladmin-discord),
  [Placeholders](https://github.com/universaladmin-mc/universaladmin-placeholders),
  [Voice Chat](https://github.com/universaladmin-mc/universaladmin-voicechat)),
  with their own releases. Their jars are no longer attached to the
  UniversalAdmin release; Modrinth is unchanged.

### Fixed

- `/admin update` picked the first jar of a release - the API javadoc - and
  refused it over the checksum. It now takes the plugin jar by name.
- `/admin update` reports every plugin on its own line: one whose release
  cannot be fetched (for example an extension without a published release)
  no longer stops the others. A missing release and a used-up GitHub request
  limit are named as such.
- "The details are in the server log" now holds for every internal error an
  action reports - its reason is logged.

## [1.5.0] - 2026-10-24

Mute in the chat, in the voice chat or both, forms instead of one prompt
after another, the whole network in the player menu - and a new license.

### Added

- **Chat, voice and full mutes**: `/chatmute` and `/voicemute` (each with an
  optional duration) next to `/mute`, which stays a full mute. With a voice
  chat connected the punish form asks where to mute, and templates take
  `chatmute [duration]` and `voicemute [duration]` steps. The player's
  notice, the staff notification, the history and `/checkban` name the
  kind; `/unmute` lifts every kind. In a network a mute takes effect on
  every server at once. See
  [docs/user/modules/moderation.md](docs/user/modules/moderation.md#chat-voice-and-full-mutes)
  and [ADR 0022](docs/architecture/decisions/0022-mute-kinds-and-voice-chat.md).
- **UniversalAdmin Voice Chat**, an official extension for Simple Voice
  Chat: voice and full mutes silence the microphone, vanished staff cannot
  be heard (`voicechat.silence-vanished`), a hidden, isolated **staff voice
  group** (`/admin voicegroup`), the voice status on the profile with a
  click to take a player out of a group. New permissions
  `universaladmin.voicechat.staffgroup` and `.manage`. See
  [docs/extensions/voicechat.md](docs/extensions/voicechat.md).
- **The whole network in the player menu**: in network mode **Online
  Players** lists every player of the network with the server they are on,
  with a **Server** filter and sorting by name or by server. A profile says
  where the player is and offers **Teleport to player**, **Bring to me** and
  **Send to server...** - also for players on this server.
- API 1.4: `MuteKind`, `PlayerStatus#chatMute`/`#voiceMute`, the
  `VoiceChat` service and `GuiForm`.

### Changed

- **Forms instead of one prompt after another**
  ([ADR 0023](docs/architecture/decisions/0023-dialog-forms.md)): punishing
  (reason, duration and mute kind in one form), adding to the whitelist
  (reason, notes, expiry), title broadcasts (title and subtitle), chat
  broadcasts (multi-line), enabling maintenance (reason, the message for
  players, whether to kick), the world border (one field per value, a
  transition slider, "use my position"), health, food, XP and speeds as
  sliders, and teleporting to coordinates (X, Y, Z and a world list).
- Text prompts accept up to 255 characters - the dialog's own limit of 32
  cut longer reasons short.
- The punishment list and detail pages show the localized type.
- **License: GPL-3.0-or-later** from this version on, for the plugin, the
  proxy plugins and the official extensions. The extension API
  (`universaladmin-api`) and the example extension stay under Apache-2.0, so
  extensions can still use any license. Versions up to 1.4.0 remain
  available under Apache-2.0. Every jar now carries its license text under
  `META-INF/` - see [docs/release/licensing.md](docs/release/licensing.md).

### Upgrading

- Replace the jars and restart; a database column is added automatically.
  Every existing mute is a full mute. For voice mutes, add
  `universaladmin-voicechat-<version>.jar` next to Simple Voice Chat on every
  server where players talk.

## [1.4.0] - 2026-10-22

Find second accounts of banned players - without storing addresses - and
the proxy checks for BungeeCord networks too.

### Added

- **Alt detection** (opt-in, `moderation.alts.enabled`): every login stores
  a keyed hash of the address - never the address itself; IPv6 counts by its
  /64 network - and accounts that share one show up as possible alts:
  `/admin alts <player>`, the **Possible Alts** button on a profile, and a
  staff hint when a player joins who shares an address with a banned
  account (on every server of a network). Optionally refuse such players
  (`moderation.alts.refuse-banned-alts`, off by default;
  `universaladmin.bypass.alt-check` exempts players). Addresses are forgotten
  after `moderation.alts.retention` (90 days); `/admin alts <player> forget`
  deletes a player's on request; viewing and forgetting are audited. New
  permissions `universaladmin.moderation.alts`, `.alts.forget` and
  `universaladmin.bypass.alt-check`. See
  [docs/user/modules/moderation.md](docs/user/modules/moderation.md#alt-detection)
  and [ADR 0020](docs/architecture/decisions/0020-alt-detection.md).
- **UniversalAdmin BungeeCord**: the proxy plugin for BungeeCord networks -
  bans, network maintenance, the network whitelist and the server-list text,
  the same `config.yml` as the Velocity plugin, `/uabungee`. On GitHub and as
  the `-bungee` version on Modrinth
  ([ADR 0021](docs/architecture/decisions/0021-bungeecord-proxy-plugin.md)).

### Changed

- The proxy checks live in one place (`proxy/common`) for both proxy
  plugins; UniversalAdmin Velocity behaves as before.

### Upgrading

- Replace the jars and restart; a new table is created automatically. Alt
  detection stays off until you switch it on. On a BungeeCord proxy, add
  `universaladmin-bungee-<version>.jar` and fill in its `config.yml` like the
  Velocity plugin's.

## [1.3.0] - 2026-10-22

Consistent punishments that escalate on their own, and a network that can
be whitelisted and keeps vanished staff hidden.

### Added

- **Punishment templates with escalation**: `/punish Steve spam` warns Steve
  the first time, mutes him for an hour the second time, and so on - steps
  per template in `punishment-templates.yml` (five examples in the server's
  language), counting earlier uses of the same template within 90 days (per
  template; `0` = forever). Also as **Punish with Template** in the moderation
  menu and `/punish` in the Discord bot. `/punish <player>` still opens the
  moderation menu (now with the templates first); from the console it lists
  what each template would do. Each step still needs its own permission. New
  permission `universaladmin.moderation.punish`. See
  [docs/user/modules/moderation.md](docs/user/modules/moderation.md#punishment-templates)
  and [ADR 0018](docs/architecture/decisions/0018-punishment-templates.md).
- **Network whitelist** (`/admin whitelist network on|off|status|add|remove|list`):
  one list for every server of the network, on top of each server's own,
  also enforced at the proxy by UniversalAdmin Velocity
  (`whitelist-check`). New permissions `universaladmin.whitelist.network`
  and `universaladmin.bypass.network-whitelist`. See
  [docs/user/modules/whitelist.md](docs/user/modules/whitelist.md#network-whitelist).
- **Vanish across the network**: vanished players are left out of the
  network list, `/admin find`, player counts, tab completion and the
  network placeholders for everyone without `universaladmin.bypass.vanish`,
  and stay vanished when switching servers even with
  `vanish.restore-on-reconnect: false`
  ([ADR 0019](docs/architecture/decisions/0019-network-whitelist-and-vanish.md)).
- Extension API 1.3: `NetworkService#vanished(UUID)`.

### Fixed

- **Whitelist metadata in network mode** was one table for every server, so
  one server's expiry sweep could remove a player from another server's
  whitelist. Each server now keeps its own; temporary entries keep their
  expiry after the upgrade.
- `%universaladmin_network_online%` and `%universaladmin_network_online_<server>%`
  no longer count vanished players.

### Upgrading

- Replace the jars - the plugin on every server, UniversalAdmin Velocity on
  the proxy, and the extensions (UniversalAdmin Placeholders 1.3 needs
  UniversalAdmin 1.3) - and restart. New tables and columns are created
  automatically, `punishment-templates.yml` is written on the first start.
  In a network, give the servers a minute to restart together: a server
  that is still on 1.2 keeps working, but does not know the network
  whitelist.

## [1.2.1] - 2026-10-22

Maintenance done right in a network: one server or all of them.

### Added

- **Network maintenance**: `/admin maintenance network on [kick] [reason]`
  closes every server of the network at once (and the proxy with
  UniversalAdmin Velocity), with its own reason, message and allow-list;
  `off`, `status`, `list`, `allow` and `deny` likewise. The GUI page has a
  second row for it. New permission
  `universaladmin.server.maintenance.network`. See
  [docs/user/network.md](docs/user/network.md#maintenance) and
  [ADR 0017](docs/architecture/decisions/0017-maintenance-scopes.md).
- **UniversalAdmin Velocity** refuses logins during network maintenance
  (bypass permission on the proxy or the network allow-list still get in)
  and shows "Maintenance" in the server list (`maintenance-check` in its
  config.yml). `/uavelocity` shows both checks.
- A server in network mode without LuckPerms says at startup that OP and
  permissions count per server, and how to share them
  ([network.md](docs/user/network.md#permissions)).

### Fixed

- **Maintenance in network mode was shared by accident**: every server used
  the same stored state, so putting one server into maintenance closed the
  others after their next restart. Each server now keeps its own.
- `/admin maintenance status` and the dashboard tile also show the
  network's maintenance.
- Import summary and allow-list audit entries no longer say "1 punishments"
  or "1 players".
- UniversalAdmin Velocity names its author in the proxy log, and no longer
  uses the deprecated event order API.
- Javadoc of the extension API: no more links to classes that only exist in
  the plugin.

### Upgrading

- Replace the jars (plugin on every server, and UniversalAdmin Velocity on
  the proxy if you use it) and restart. A new table (`ua_maintenance`) is
  created and the old maintenance state copied into it - every server keeps
  the maintenance it had. In a network, give every server a
  `network.server-name` if you have not yet.

## [1.2.0] - 2026-10-21

Switching made easy: bring your bans over from LiteBans, AdvancedBan, the
vanilla ban lists or EssentialsX. Plus PlaceholderAPI placeholders and a
Discord bot, both as official extensions with their own Modrinth pages.

### Added

- **Import from other plugins**: `/admin import` brings bans (also IP
  bans), mutes, warnings and kicks over from **LiteBans** (MySQL/MariaDB or
  its H2 file), **AdvancedBan** (MySQL or its HSQLDB files), the **vanilla
  ban lists** and **EssentialsX** (mutes; jails become staff notes) - with
  reasons, dates, who issued and who lifted them, and what is still in
  force. A preview shows everything before anything is written; running it
  again only imports what is new; players who never joined become known by
  name. Vanilla entries are moved so unbans work. See
  [docs/user/import.md](docs/user/import.md).
- **UniversalAdmin Placeholders** - a new official extension for
  PlaceholderAPI: `%universaladmin_vanished%`, `_muted`,
  `_mute_remaining`, `_warnings`, `_online` (without vanished players),
  `_staff_online`, `_open_reports`, `_maintenance`, network counts and more.
  See [docs/extensions/placeholderapi.md](docs/extensions/placeholderapi.md).
- **Discord bot mode** for UniversalAdmin Discord: two-way staff chat,
  slash commands (`/ban`, `/mute`, `/kick`, `/warn`, `/unban`, `/unmute`,
  `/history`, `/check`, `/find`, `/ua <any admin command>`) with player
  autocomplete, and reports with Claim / Resolve / Reject buttons. Discord
  roles map to permission nodes; everything is checked and audited like in
  game. Webhook mode stays the default. See
  [docs/extensions/discord.md](docs/extensions/discord.md).
- Extension API 1.2: `Actor.remote` / `ActorType.REMOTE`, `RemoteCommands`
  and `StaffChat` ([ADR 0016](docs/architecture/decisions/0016-remote-actors.md)).
- Extension API 1.2: status services for displays
  (`dev.universaladmin.status`: `PlayerStatus`, `ReportOverview`,
  `MaintenanceStatus`) and `PlayerDirectory#addIfAbsent`.
- New permission `universaladmin.moderation.import`.

### Upgrading

- Replace the jar and restart. A new table (`ua_import_records`) is created
  automatically; nothing else changes.

## [1.1.0] - 2026-10-20

The first stable release: commands for everything, a report system, chat
tools, staff notes, an in-game settings editor, network mode for Velocity
and BungeeCord networks, a public extension API and the first official
extensions. One jar runs on Paper 1.21.7 - 1.21.11 and 26.1.1 - 26.3.
Upgrading from an alpha is automatic - see "Upgrading" below. (1.0.0 was
never published on its own; everything planned for it is part of 1.1.0.)

### Added

- **Commands for every module** under `/admin` (aliases `/ua`, `/uadmin`),
  with tab completion and a clickable `/admin help`. Optional top-level
  shortcuts such as `/kick`, `/ban`, `/mute`, `/warn`, `/history`,
  `/vanish`, `/heal`, `/gm`, `/invsee`, `/broadcast`, `/maintenance`, `/lag`
  (`commands.shortcuts.enabled`/`disabled`; `/universaladmin:<label>` always
  works). Full list: [docs/user/commands.md](docs/user/commands.md).
  - Moderation: kick, ban/tempban/ipban (`/ban Steve 7d griefing`),
    mute/tempmute, warn/unwarn, freeze/unfreeze, unban/unmute, history,
    check, moderate, vanish, godmode, nocollision, staff [recover], notes.
  - Players: player, info (`/seen`), heal, feed, extinguish, fly, gamemode,
    speed, tp, tphere, invsee, endersee, clearinv.
  - Server: broadcast, server status/title/actionbar/shutdown/restart/cancel,
    maintenance on/off/allow/deny/list.
  - Worlds: worlds, world info/tp/time/weather/difficulty/setspawn/border/
    gamerule. Whitelist: on/off/add (also players who never joined, with an
    optional duration)/remove/list. Performance: perf, entities [clear].
    Audit: audit [player] [page]. Core: status, modules, reload, update.
- **Reports module**: `/report <player> <reason>` for everyone (cooldown and
  open-report limit), instant clickable staff notifications with a sound, a
  reminder on join, a reports GUI with claim/resolve/reject and teleports to
  the player or the report location, a "Reports" button on every profile,
  and a thank-you to the reporter. See
  [docs/user/modules/reports.md](docs/user/modules/reports.md).
- **Chat module**: staff chat (`/sc`, toggle mode, or a `#` prefix), chat
  lock, slow mode and clear chat - commands, GUI page, audited. See
  [docs/user/modules/chat.md](docs/user/modules/chat.md).
- **Staff notes** about players (profile button, `/admin notes`, a hint for
  staff when a player with notes joins).
- **Team notifications**: every punishment and pardon is announced to online
  staff with `universaladmin.moderation.notify`.
- **Settings editor**: every setting of the core, every module and every
  extension is editable in-game (`/admin` → Settings, `/admin settings
  get|set|reset|list`); changes are validated, written to `config.yml` with
  its comments intact, applied live where possible and audited. Sensitive
  values (database password) stay file-only.
- **Extension API** (`universaladmin-api`): extensions are ordinary Paper
  plugins with `depend: [UniversalAdmin]` that register modules through
  `UniversalAdminProvider.get().extensions()` - with commands, GUI pages,
  main-menu entries, profile buttons, audited actions, permissions,
  settings, translations, database migrations and audit/action listeners,
  all cleaned up automatically when the extension is disabled. Published
  with every release (binary, sources, javadoc). Developer guide:
  [docs/extensions/getting-started.md](docs/extensions/getting-started.md).
- **UniversalAdmin Discord** - the first official extension: posts
  punishments, reports, restarts, maintenance and whitelist changes to a
  Discord channel via a webhook ([docs/extensions/discord.md](docs/extensions/discord.md)).
- **Live inventory and ender chest editor**: changes show up in both
  directions within a tick - what the player does appears in the editor,
  what staff change lands in the player's inventory. Laid out like the
  player's own screen (storage, hotbar, armor, offhand); one audit entry
  per editing session with the number of changed slots.
- **Network mode** for servers behind a Velocity or BungeeCord proxy that
  share one MySQL database (`network.enabled`): a Network menu with every
  server - also those without UniversalAdmin - and its players, `/admin
  network`, `/admin find <player>`, cross-server `/admin tp` and `tphere`
  (you land right next to the player), `/admin send`, `/admin connect`,
  network-wide `/admin alert`; bans, mutes, warnings, kicks and freezes
  take effect on every server at once; staff chat, staff notifications and
  report alerts across all servers, tagged with the server; one audit log
  for the network, every entry tagged with its server; commands find every
  player of the network. See [docs/user/network.md](docs/user/network.md).
- **UniversalAdmin Velocity** - an optional proxy plugin that turns banned
  players away at the proxy, before they reach any server (also servers
  without UniversalAdmin), with a configurable ban screen and
  `/uavelocity`. Published next to the plugin on GitHub and Modrinth.
- **One jar for many Minecraft versions**: Paper (and Purpur) 1.21.7 -
  1.21.11 and 26.1.1 - 26.3, Java 21 or newer. Every listed version is
  compiled against and boot-tested; a weekly check tests new Paper
  versions and adds them to the newest release on Modrinth as soon as
  they pass ([docs/user/installation.md](docs/user/installation.md)).
- An example extension (`examples/example-extension`) as a template.
- Ready-made LuckPerms role templates (helper, moderator, admin) in
  [docs/user/permissions.md](docs/user/permissions.md).
- The main menu and module names are translated (`menu.*` keys).

### Changed

- The shipped `config.yml` lists every setting of every module, with
  comments, grouped by module (`moderation.vanish.*`, `server.countdown.*`,
  `players.gui.*`, ...).
- The audit log shows player names instead of UUIDs in targets and
  summaries.
- **Precise feedback everywhere**: every command and every GUI button says
  exactly what it did - "Spawn of world set to 120 64 -30", "Banned Steve
  for 7d. Reason: griefing #42", "Removed 37 entities in world" - instead
  of "Done.", and command and GUI show the same text. Extensions get the
  same through `ActionResult.success(value, key, args...)`.
- Every reply carries a short `[UA]` prefix (`command.prefix`, may be set
  to `""`) - in chat after a GUI click too.
- **Staff mode tools work at range**: aim at a player and right-click - the
  tool acts on the player the actionbar names, up to
  `moderation.staffmode.target-range-blocks` (now 128 blocks, through
  walls), not only on someone close enough to click directly.
- Menu item texts are consistently styled (white names, gray lore - no
  more purple italic lore lines).
- The update check and `/admin update` compare versions properly and never
  offer an older release.
- Releases on GitHub additionally carry the Discord extension, the
  Velocity plugin and the API jars; Modrinth versions are marked as
  release instead of alpha and list every supported Minecraft version.
- Built for Java 21 (was 25), so servers on 1.21.x run it too.
- Extensions: `UniversalAdmin.network()` (servers, players, messages
  between servers, moving players), the `PlayerDirectory` service (find a
  player by name or UUID network-wide) and `CommandInvocation.withPlayer`
  for commands that take any known player.

### Fixed

- Settings of modules (vanish, freeze, staff mode, reports, ...) were only
  read from `config.yml` after an `/admin reload`; they now apply from the
  start.
- New texts added in an update showed up as `[missing: ...]` because the
  copied language files were never updated; the bundled texts are now the
  fallback for every key.
- A typo in a language file stopped the whole plugin from starting; the
  file is now skipped with an error in the log.
- Staff notifications (performance alerts, update notices, frozen-player
  disconnects) showed raw `<yellow>` tags instead of colours.
- Confirmation dialogs went back to the wrong page on "cancel", and a
  quick double click could confirm a dangerous action twice; GUI buttons
  now ignore double clicks.
- `/admin update` could "update" to an older version on a server running a
  newer build.
- The inventory editor did not show the player's own changes while it was
  open and could overwrite them with its outdated copy; it also wrote an
  audit entry for every single click.
- Punishing a player who was offline stored their UUID instead of their
  name in the history.
- The Freeze Tool could freeze and immediately unfreeze with one click.
- Several servers starting at the same time on a new MySQL database could
  run the same schema migration twice; migrations now run under a
  database lock, and a migration added later is applied even if newer
  ones already ran.
- Console commands sent over RCON got no reply.
- "Could not save lang/en_US.yml ... already exists" warnings on every
  start.

### Security

- Text typed by players and staff (reasons, report texts, chat, notes,
  filters) can no longer inject MiniMessage formatting, hover or click
  events into messages other players see - every message argument is
  escaped ([ADR 0012](docs/architecture/decisions/0012-safe-messages.md)).
- Discord messages never ping anyone (`allowed_mentions` disabled), and the
  webhook URL is never logged.

### Upgrading from 0.1.0-alpha

- Replace the jar and restart. `config.yml` is migrated automatically
  (config version 3): module settings move under their module's section
  and the new sections (`commands`, `network`, ...) are added. Nothing you
  set is lost or overwritten.
- New database tables (`ua_reports`, `ua_player_notes`) are created
  automatically.
- Your `lang/*.yml` files are kept; every text you did not change now comes
  from the plugin itself, so new texts appear automatically.
- New permissions to hand out: `universaladmin.reports.*`,
  `universaladmin.chat.*`, `universaladmin.moderation.notes`,
  `universaladmin.moderation.notify`, `universaladmin.status`,
  `universaladmin.network.*` - and `universaladmin.reports.create` is
  granted to everyone by default.
- Running a network? See [docs/user/network.md](docs/user/network.md).

## [0.1.0-alpha.5] - 2026-08-26

### Added

- Every GitHub release is now automatically mirrored to the `universaladmin`
  Modrinth project as a new version (`Kira-NT/mc-publish`, the new
  `MODRINTH_TOKEN` repository secret). See
  [docs/release/releasing.md](docs/release/releasing.md#modrinth).
- The `universaladmin` Modrinth project page is now filled in: icon
  (`assets/icon.png`), title, summary, description, categories, license, and
  links - content lives in [docs/release/modrinth.md](docs/release/modrinth.md).

## [0.1.0-alpha.4] - 2026-08-26

## [0.1.0-alpha.3] - 2026-08-26

### Changed

- Releases are no longer flagged "Pre-release" on GitHub, `-alpha`/`-beta`/
  `-rc` versions included - the project's status is already communicated by
  the version string and the README, not GitHub's separate prerelease flag.
  See [docs/release/releasing.md](docs/release/releasing.md#version-scheme).
- The telemetry endpoint is no longer a config value: `telemetry.endpoint`
  has been removed from `config.yml` and `CoreSettings`, and every heartbeat
  now goes to the official `nicki41-telemetry` instance, fixed in
  `TelemetryBootstrap`. `telemetry.enabled` remains the only switch. This
  also means an old `config.yml` with a leftover `telemetry.endpoint` value
  (e.g. an explicit empty string) no longer has any effect.

### Fixed

- `auto-release.yml`'s version-bump commit/tag push had no recovery if
  `main` moved between checkout and push (hit for real when a backlog of
  delayed Actions runs raced each other) - now retries up to 5 times, each
  attempt recomputing from a fresh `git fetch`/`reset --hard origin/main`.

## [0.1.0-alpha.2] - 2026-08-26

### Added

- **Automatic update checks**: `dev.universaladmin.update` polls the GitHub
  releases API on a jittered interval (default every 6 hours) and, when a
  newer version exists, notifies staff (`universaladmin.update.notify`) and
  logs a console warning. `/admin update` (`universaladmin.update.apply`)
  downloads the latest release's jar into Bukkit's own `plugins/update/`
  folder (verified against its published SHA-256 checksum) - applied at the
  next restart, never a live hot-swap. `update.check-for-updates` (default
  `true`) is the on/off switch; `update.check-interval` configures the
  background timer.
- Empty-slot placeholders in the Players module's and Staff-Mode's
  inventory/ender-chest editors: a dyed-gray leather armor piece per slot
  (helmet/chestplate/leggings/boots), a grayed-out shield for offhand, and a
  visibly distinct hotbar row - `EmptySlotPlaceholder`, stripped back to
  `null` before ever writing to a real inventory.

### Changed

- `TelemetryPayload`'s wire format gained a `pluginId` field (fixed:
  `"universaladmin"`) and renamed `universalAdminVersion` to
  `pluginVersion` - the shape a shared, multi-plugin telemetry backend
  expects (see [docs/user/telemetry.md](docs/user/telemetry.md)). What's
  collected and the opt-out are unchanged.
- `telemetry.endpoint` now defaults to `https://telemetry.0nicki.de/v1/telemetry`
  (the official `nicki41-telemetry` instance) instead of empty - a fresh
  install now reports anonymous usage statistics out of the box;
  `telemetry.enabled: false` (or clearing `telemetry.endpoint`) still turns
  it off entirely. See [docs/user/telemetry.md](docs/user/telemetry.md).

### Fixed

- Closing a live inventory/ender-chest editor (Players module or the
  Staff-Mode Inspector tools) showed the "Done." confirmation twice - both
  halves of the split main-storage/equipment write notified independently;
  now only the first does.

## [0.1.0-alpha.1] - 2026-08-26

### Added

- **Anonymous usage statistics** (`dev.universaladmin.telemetry`):
  `InstallationIdentity`/`InstallationIdentityStore` (128 bits from
  `SecureRandom`, derived from nothing, persisted in
  `installation-id.yml`), `TelemetryPayload` (exactly six fields),
  `TelemetryClient` with `HttpTelemetryClient` (JDK HTTP client, short
  timeouts, no redirects, response discarded) and `NoOpTelemetryClient`,
  `TelemetryService` (enabled check on every heartbeat, player counts read
  on the main thread, the request runs in the background, failures are
  swallowed and only warned once per run), `TelemetryScheduler` (a
  delayed start, an interval with jitter, its own daemon thread), and
  `TelemetryBootstrap` (wiring with three outcomes: off / no endpoint /
  active). New settings `telemetry.enabled` (switchable live),
  `telemetry.endpoint` (empty by default - **nothing** is sent by
  default), and `telemetry.interval`. Full documentation including
  everything that's never collected:
  [docs/user/telemetry.md](docs/user/telemetry.md).
- Tests for telemetry with zero real network requests: id
  generation/persistence, "disabled means zero requests", a payload
  without player identities, serialization, an endpoint failure with no
  side effect, jitter bounds, scheduler cleanup.
- `LICENSE` (Apache-2.0, unmodified official license text) and a
  licensing decision with rationale in
  [docs/release/licensing.md](docs/release/licensing.md).
- `docs/development/architecture-rules.md` - the binding architecture,
  package, threading, settings, module, security, dependency, and test
  rules as regular developer documentation.
- `docs/release/releasing.md` - a reproducible release process
  (version → CHANGELOG → build → commit → tag → push).
- `.github/workflows/release.yml` - a `v*` tag automatically produces a
  GitHub release: a tag-vs-project-version check, a build including
  tests, the shaded jar plus a SHA-256 file as assets, prerelease
  detection for `-alpha`/`-beta`/`-rc`. `contents: write`, no additional
  secrets. Also callable directly (`workflow_call`, with a `tag` input) by
  `auto-release.yml` below, not only by its own tag-push trigger.
- `.github/workflows/auto-release.yml` - releases automatically after any
  push to `main` that changes more than docs/CI metadata: bumps the
  `-alpha.N` counter in `build.gradle.kts`, moves the `CHANGELOG.md`
  `[Unreleased]` section into a dated one, commits, tags, and calls
  `release.yml`. Skips a beta/rc/stable version bump (a bigger decision
  than this workflow makes on its own) and its own release commits (no
  loop). See [docs/release/releasing.md](docs/release/releasing.md).
- A `printVersion` Gradle task as the single source of the project
  version for CI (the tag check, artifact naming).
- Issue forms (`bug_report.yml`, `feature_request.yml`) and
  `ISSUE_TEMPLATE/config.yml` pointing at private vulnerability reporting
  instead of public security issues.

- Project architecture defined and documented (see ARCHITECTURE.md,
  docs/architecture/, ADRs under docs/architecture/decisions/).
- Gradle setup (Java 25 toolchain, Shadow plugin, SQLite/MySQL drivers,
  JUnit 5).
- Plugin bootstrap (`UniversalAdminPlugin`) with manual dependency wiring.
- Core abstractions: `Module`, `Action`/`ActionResult`, `GuiPage`,
  `Repository`/`Migration`, `PermissionRegistry`, `ServiceRegistry`,
  `AuditService`, `MessageService`, `NotificationService`, `TaskScheduler`.
- Eight module skeletons: Players, Moderation, Server, Worlds, Whitelist,
  Performance, Audit Log, Settings. `Players` as the complete reference
  implementation (repository → service → action, including a migration).
- Test infrastructure with example tests (registry, permission
  validation, a service with an in-memory fake, migrations against a
  real SQLite database).

- Core bootstrap lifecycle (`onLoad`/`onEnable`/`onDisable`) with a clear
  separation between critical core components (config, scheduler,
  storage/migrations, shared registries - failures abort the whole
  plugin start) and individual modules (failures are isolated, see
  `ModuleManager`).
- Internal module lifecycle system: `ModuleDescriptor` (metadata
  including dependencies, settings/permission namespace, an optional GUI
  icon placeholder), `ModuleState`
  (`DISCOVERED`/`LOADED`/`ENABLED`/`DISABLED`/`FAILED`), `ModuleRegistry`
  (state tracking), `ModuleManager` (dependency ordering, failure
  isolation), `ModuleResources` (automatic release of
  listeners/tasks/registry entries on disable). See
  docs/architecture/modules.md.
- `PluginStatus`/`ComponentStatus` - a live snapshot of version, uptime,
  active/failed modules, coarse database/web status.
- `/admin` command (aliases `/ua`, `/uadmin`) as a status placeholder,
  rendering `PluginStatus`.
- `unregister(...)` on `ActionRegistry`/`GuiRegistry`/`PermissionRegistry`
  for module-disable cleanup.
- Tests for the module lifecycle system (`ModuleManagerTest`):
  registration, a duplicate module id, lifecycle ordering, failure
  isolation, disable cleanup, dependency ordering, cycle detection, a
  missing dependency.

- Typed settings system (`dev.universaladmin.settings`):
  `SettingKey<T>`/`SettingType<T>`/`SettingValidator<T>`/`SettingDefinition<T>`/
  `SettingValue<T>`/`SettingRegistry`/`SettingsService`, with built-in
  types for string/boolean/int/long/double/Duration/enum/string list,
  validators for min/max/regex/multiple-of, and namespacing between core
  settings and future module/extension settings. See
  docs/development/settings.md and ADR 0007.
- `CoreSettings` - registers the complete `config.yml` tree (`general`,
  `database`, `gui`, `audit`, `modules`, `performance`, `maintenance`,
  `web`); `modules.*` now actually controls whether a built-in module
  gets registered at all.
- `config.yml` versioning: `config-version`, `ConfigMigration`/
  `ConfigMigrationRunner` (`dev.universaladmin.config`) - an existing
  user config gets migrated on future schema changes instead of
  overwritten.
- A safe `/admin reload` (`ReloadConfigAction`, permission
  `universaladmin.reload`) - only ever reloads UniversalAdmin's own
  `config.yml`, never Bukkit's global `/reload`. Restart-required
  settings are reported as "pending restart" on change instead of
  applied live.
- Multi-language message system: `lang/en_US.yml` (default/fallback) and
  `lang/de_DE.yml`, `YamlLocaleMessageService` with a fallback chain
  (active locale → `en_US` → a visible `[missing: ...]` marker with a
  one-time debug log), `ComponentMessages` as a MiniMessage renderer for
  in-game output, kept separate from plain string resolution (for web
  reuse).
- Tests for the settings/localization system: defaults, invalid values
  (parse/validation errors → fallback instead of a crash), enum parsing,
  duration parsing, duplicate setting keys, locale fallback, parameter
  interpolation.
- `DatabaseHealth` (`DISCONNECTED`/`CONNECTING`/`READY`/`FAILED`),
  tracked by `StorageService` and mapped onto the existing
  `ComponentStatus` in `UniversalAdmin#status()` - see
  docs/architecture/storage.md#health.
- SQLite pragmas in `DataSourceFactory` (`journal_mode=WAL`,
  `synchronous=NORMAL`, `foreign_keys=on`, `busy_timeout=5000`).
- `Transactions` (`dev.universaladmin.storage`) - a helper for repository
  methods that need to run multiple statements atomically (commit/
  rollback) over one connection.
- `StorageException` - a generic unchecked wrapper for `SQLException` in
  the storage foundation itself (`StorageService`, `Transactions`).
- `docs/user/database.md` - user documentation for SQLite vs.
  MySQL/MariaDB (when which, creating a MySQL user, behavior on startup
  failure, backups).
- Tests: `StorageServiceTest` (SQLite init, health states, failure on an
  invalid path), `TransactionsTest` (commit, rollback on error),
  `JdbcPlayerProfileRepositoryTest` (the repository foundation end to
  end against a real SQLite database), database-type parsing in
  `SettingTypesTest`, an explicit "no duplicate migration run" assertion
  in `MigrationRunnerTest`.
- A reusable in-game GUI framework (`dev.universaladmin.gui`):
  `AbstractGuiPage`/`AbstractListGuiPage` (navigation, permission-driven
  visibility, pagination, async loading with loading/empty/error state),
  `GuiSession`/`GuiSessionManager` (per-player state with no held
  `Player` references, cleanup on disconnect/a real inventory close),
  `GuiListener` as the single, centrally registered click/drag handler,
  `GuiLayout`/`Pagination` as pure, tested slot/pagination logic,
  `IconProvider`/`MaterialIconProvider` as the central material
  resolution, `ConfirmationDialog` (danger level NORMAL/WARNING/
  DANGEROUS), `SelectionDialog`, `GuiTextInput` (a free-text/search flow
  via the Paper dialog API instead of packet hacks/anvil/sign) - see
  docs/development/gui-framework.md.
- `MainMenuPage`: the `/admin` main menu with one button per built-in
  module, filtered by actual `ModuleState.ENABLED` and permission;
  `PlaceholderGuiPage` as the "not built yet" target page per module. A
  new permission `universaladmin.menu.open`.
- `ModuleDescriptor.icon()` set for all eight built-in modules
  (previously `null` everywhere, see `GuiIcon`).
- Tests for the GUI framework: `PaginationTest`, `GuiLayoutTest`,
  `GuiSessionTest`, `GuiSessionManagerTest`, `GuiButtonVisibilityTest`,
  `GuiClickContextTest` (the navigation stack), `GuiListenerTest`
  (click cancel/dispatch, close/quit cleanup).
- `GuiView#onChange` - a live-sync hook `GuiListener` runs one tick after a
  click/drag it let through, on top of the existing `onClose`. Used by the
  Players module's inventory/ender chest editors and the new Staff-Mode
  Ender Chest Inspector tool so an edit mirrors onto the real target
  immediately instead of only when the viewer closes the GUI.
- Staff-Mode **Ender Chest Inspector** tool (`EnderChestInspectorPage`),
  alongside a now-live (not read-only) Inventory Inspector - both gated on
  the Players module's own `...inventory.edit`/`...enderchest.edit`
  permissions. See [docs/user/modules/staff-tools.md](docs/user/modules/staff-tools.md).
- Staff-Mode **Teleport Picker** tool: opens a player list, then a
  "teleport to them"/"bring them" choice, routed through the Players
  module's own audited `TeleportPlayerAction` - replaces Random Teleport.
- Staff-Mode target tracking now searches by look direction within a
  configurable range (`moderation.staffmode.target-range-blocks`, default
  40) instead of a 6-block, wall-blocked ray trace, and sends a persistent
  actionbar naming the current target. The Player Inspector tool's head
  always shows the current target now, regardless of which tool is held.
- Per-action success messages in the Moderation GUI (`ModerationGuiActions`)
  - naming the target, reason, and duration where relevant - instead of a
  single generic "Done." for every action.
- Audit log GUI filtering by actor, module, and time range
  (`AuditLogFilterPage`), on top of the existing success/failure toggle -
  the query layer already supported all of this, only the GUI was missing.
  See [docs/user/audit-log.md](docs/user/audit-log.md).

### Changed

- The binding development rules now live under
  `docs/development/architecture-rules.md`; every reference in source
  code and documentation points there.
- `README.md` brought to a public-facing state (status, features,
  requirements, quick start, database, permissions, anonymous
  statistics, extensions/web app explicitly marked as planned, license).
- `CONTRIBUTING.md` and `SECURITY.md` reworked: setup, architecture,
  tests, style, PR flow and private vulnerability reporting respectively,
  a telemetry/privacy section, and supported versions.
- `.github/workflows/build.yml` runs on `push`/`pull_request` against
  `main`, sets up JDK 25 (build toolchain) and 21 (runs Gradle), uploads
  the jar under a versioned artifact name.
- The PR template gained checklist items for secrets, localization,
  threading, and telemetry documentation.
- `.gitignore` gained build/IDE/runtime/database/secret patterns as well
  as purely local notes files.
- Target Paper version set to 26.2 (`paper-api:26.2.build.115-stable`).
  Paper 26.2 is only published for JVM 25+, so the Java toolchain was
  raised from the originally planned version 21 to 25 - see
  `build.gradle.kts` and `plugin.yml` (`api-version: '26.2'`).
- `Module` is now two-phase (`onLoad` then `onEnable`) instead of just
  `onEnable`; `id()`/`displayName()` are replaced by `descriptor()`
  (`ModuleDescriptor`). All eight built-in modules updated.
- `UniversalAdminCommand` now shows a `PluginStatus` report instead of
  just the list of loaded modules, and is registered under `/admin`
  instead of `/ua`.
- `ConfigService`/`YamlConfigService` removed, replaced by
  `SettingsService`/`YamlSettingsService` (see above).
  `UniversalAdmin.config()` is now `UniversalAdmin.settings()`
  (`SettingsService`) plus `UniversalAdmin.settingRegistry()`
  (`SettingRegistry`).
- `messages_en_US.yml` (a file at the plugin root) replaced by
  `lang/en_US.yml`/`lang/de_DE.yml`; `YamlMessageService` (one fixed
  locale) replaced by `YamlLocaleMessageService` (multiple locales, a
  fallback chain, reads the active locale live from `general.language`).
- `/admin` (no argument) now opens `MainMenuPage` for a player instead
  of the text status report; for console/command blocks, the status
  report is unchanged. `/admin reload` unchanged. `UniversalAdmin`'s
  constructor gained a new required field, `GuiFramework`
  (`UniversalAdmin#guiFramework()`).

- **Players** complete: a player browser GUI (online/offline/last-seen/
  search), a profile page, ~20 actions (teleport, heal, effects,
  gamemode, inventory/ender chest editor), fine-grained permissions,
  audit. See [docs/user/modules/players.md](docs/user/modules/players.md).
- **Moderation** complete: a punishment repository/service (kick/ban/
  tempban/ipban/mute/tempmute/warn/freeze/unban/unmute/removewarn/
  unfreeze), join/chat enforcement, a GUI wizard, fine-grained
  permissions, audit, plus vanish/godmode/no-collision/staff mode
  (crash-safe snapshot/recovery, `/admin staff recover`). See
  [docs/user/modules/moderation.md](docs/user/modules/moderation.md) and
  [docs/user/modules/staff-tools.md](docs/user/modules/staff-tools.md).
- **Server** complete: a live dashboard (version/uptime/players/memory/
  CPU/DB status/modules), broadcast (message/title/actionbar), its own
  maintenance-mode system (repository/service, join enforcement,
  allow-list), shutdown/restart with dangerous-action confirmation and a
  configurable countdown + cancel, `/admin server ...`, fine-grained
  permissions, audit. See [docs/user/modules/server.md](docs/user/modules/server.md).
- **Worlds** complete: a world browser/profile (environment/seed/spawn/
  border/players/chunks/entities/time/weather/difficulty),
  teleport/spawn/time/weather/difficulty actions, world border
  management, a dynamic gamerule GUI (reads `World#getGameRules()` at
  runtime), fine-grained permissions (seed kept separate), audit. See
  [docs/user/modules/worlds.md](docs/user/modules/worlds.md).
- **Whitelist** complete: native whitelist wrapping (enable/disable/
  list/add/remove) plus its own metadata (added-by/at, reason, notes,
  expiration), time-limited entries with a join check and an hourly
  sweep, a strict ownership model, fine-grained permissions, audit. See
  [docs/user/modules/whitelist.md](docs/user/modules/whitelist.md).
- **Audit Log** complete (GUI side): a full `AuditEvent` (actor/action/
  module/target/source/success/reason/old-new value/world position/
  metadata/correlation id), automatically populated by `ActionExecutor`,
  a filtered, paginated `AuditService#query`, a working GUI (a list with
  a success/failure filter, a detail page), hourly configurable
  retention. `/admin audit` commands still open. See
  [docs/user/audit-log.md](docs/user/audit-log.md).
- **Performance** complete: cached TPS/MSPT/memory/world/entity sampling
  on a configurable interval (never recomputed per GUI render), a
  dashboard, a per-world performance view, an entity overview (grouped
  by type/world), a short in-memory history, staff alerts on TPS/MSPT/
  memory thresholds, a narrowly scoped Entity Clear (never players,
  configurable protected types, preview, confirmation, audit),
  fine-grained permissions. See
  [docs/user/modules/performance.md](docs/user/modules/performance.md).

### Fixed

- **Critical: every module-owned table was never created**
  (`player_profiles`, `punishments`, `server_maintenance_state`,
  `whitelist_entries`, `vanish_state`, ...) - `UniversalAdminPlugin`
  only called `storage.migrations().runPending()` once, before any
  module was even enabled. But every module only registers its own
  migration(s) *during* its own `onEnable` - without a second
  `runPending()` call afterward, those migrations never ran. Affected
  every module except Audit Log (whose two migrations were registered
  before that one, single call) - among other things, the cause of
  "storage error" in the Moderation/punishment module, "unexpected
  error" in maintenance mode, and broken whitelist/vanish state on join.
  See [docs/architecture/threading.md](docs/architecture/threading.md).
- `worlds.gui.action` existed twice as a sibling key in
  `lang/en_US.yml`/`de_DE.yml` (once for success/error messages, once
  for button labels) - YAML doesn't really allow that, Bukkit's loader
  silently takes the last entry (a "duplicate keys found" warning at
  startup). Button labels renamed to `worlds.gui.buttons`.
- Player lists (Players, Whitelist, audit log detail) showed the generic
  Steve head everywhere instead of the real player skin - `GuiItem`
  gained a new `playerHead(OfflinePlayer, ...)` factory method
  (`SkullMeta#setOwningPlayer`), now used by every player-representing
  tile.
- **Critical: the plugin didn't start at all on a real Paper server**
  (`HikariConfig: Failed to load driver class dev.universaladmin.libs.sqlite.JDBC`).
  Two interacting Shadow-plugin issues, neither detectable by the test
  suite (which runs against unshaded, unminimized dependencies) - only
  surfaced by an actual server start:
  - `shadowJar { minimize() }` stripped both JDBC drivers from the jar
    entirely, because they're only loaded reflectively via
    `HikariConfig#setDriverClassName` - invisible to `minimize()`'s
    static-reachability analysis. Both drivers are now explicitly
    excluded from minimization.
  - `org.sqlite` was being relocated like any other dependency - which
    breaks the JNI linking of the bundled native SQLite library
    (`ClassNotFoundException: org/sqlite/core/NativeDB`), since its
    compiled binary hardcodes the original class name. `org.sqlite` is
    now deliberately no longer relocated (but still ships bundled) - see
    [docs/development/architecture-rules.md](docs/development/architecture-rules.md)
    and `build.gradle.kts`.
  - A new Gradle task, `verifyShadedJarDrivers` (runs as part of
    `check`/`build`): opens a real SQLite connection exclusively through
    the finished, built jar (no other classpath entry), so this exact
    class of failure can never come back unnoticed again. See
    `ShadedJarDriverSmokeTestMain`.
- `PlayerProfileIndexMigration`/`ModerationPunishmentIndexMigration`
  used `CREATE INDEX IF NOT EXISTS`, which real MySQL (unlike
  SQLite/MariaDB) doesn't support - removed, since `MigrationRunner`
  already guarantees every migration runs at most once. See
  [docs/architecture/storage.md#dialect-differences](docs/architecture/storage.md#dialect-differences).
- Freezing a player sent the target two notices for one click of the
  Freeze Tool - `PlayerInteractEntityEvent` fires once per hand for a
  single physical right-click, and `StaffModeGuardListener` dispatched on
  both. Now only the main-hand firing is handled.
- `core:performance.clear-entities` failed to record its audit event on
  every run (`IllegalArgumentException: Unsupported audit metadata value
  type ... ListN`) - its metadata put the selected entity types in
  directly as a `List`, which the audit metadata codec only ever accepted
  String/Number/Boolean/null for. Now joined into a single string, same as
  the value already shown in the audit summary.
