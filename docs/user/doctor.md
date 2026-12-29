# Doctor

`/admin doctor` looks at your server and says what is wrong with it and what
to do about it. In game it opens a menu page, which is also behind the
**Doctor** button on the [Server page](modules/server.md). From the console it
prints the same as text. A remote console (RCON) hangs up before the checks
are done, so there the result goes into the server log.

You need the permission `universaladmin.doctor`. Operators have it, and so do
the [staff ranks](team.md) admin and owner - after an update from an older
version only once `ranks.rights-version` is `"2.5"` or newer, see
[Give more, or less](team.md#give-more-or-less).

It only looks. Nothing is changed, and nothing is sent anywhere.

- **Red (Problem)** - something does not work, or anybody can get in.
- **Yellow (Hint)** - it works, but you should know about it.
- **Green (OK)** - everything else, in one line. In the menu, move the mouse
  over the green pane for the details.

Whoever may use the doctor is told after joining if something is red, once per
start of the server. It is one of the [alerts](alerts.md) everybody can switch
off: `/admin alerts doctor off`.

The worst comes first. Every check has five seconds. One that takes longer or
fails is a yellow line of its own, and the others still answer.

## What it checks

| Check | Red | Yellow |
|---|---|---|
| Database | does not answer, reports an error, has lost its tables, or cannot save anything, for example because another program holds the file | takes half a second or longer; or the last entry of the audit log could not be saved |
| Modules | a module or extension did not start, with the reason: something it needs is missing or switched off, its tables could not be set up, it was built for another version, or an error | - |
| config.yml | the file has a mistake and cannot be read; or the value that says which database to use cannot be used, so that you may be running with another, empty one | any other value that cannot be used; edited, but `/admin reload` is missing; or changed, but only used after a restart |
| Login | anybody can join under any name (`online-mode=false` and nothing else that checks); or nobody can join through the proxy, because the server checks the accounts itself | BungeeCord mode, see below |
| Disk space | less than 500 MB left, or nothing can be written into the plugin folder | less than 2 GB left, or a folder cannot be read |
| Plugins | an extension of UniversalAdmin is installed but not running | another plugin is not running; a plugin threw errors in the last 24 hours |
| Network | `network.enabled` with SQLite, which cannot work | a server has been silent for 30 seconds, the versions of UniversalAdmin differ, or the clock is more than 5 seconds off |
| Update | - | a downloaded update waits for the restart, or a newer version is known but not downloaded |
| Audit log | - | `audit.enabled` is off |
| Permissions | - | five or more operators and no permission plugin |

Extensions can add checks of their own.

Good to know:

- **Login behind a proxy:** with Velocity forwarding and its secret
  (`config/paper-global.yml`) only players from your proxy get in, and the line
  is green. In [BungeeCord mode](network.md#1-the-proxy) the server believes whoever
  connects. Somebody who reaches its port without the proxy can be any
  operator. The doctor cannot see your firewall, so this line stays yellow,
  unless [BungeeGuard](https://github.com/lucko/BungeeGuard) is running or
  `server-ip` only lets programs on the same machine in. Whether the proxy
  itself checks the accounts is in its own config, which the doctor does not
  see either.
- **Login plugins** such as AuthMe, nLogin, LoginSecurity, OpeNLogin or
  LibreLogin count as a check of the accounts, but not in BungeeCord mode: they
  ask for the password of a name, and whoever comes past the proxy also chooses
  the UUID, which is what makes somebody an operator.
- **Before you change `online-mode`** on a server people already play on, make
  a backup: every player gets another UUID, and inventories, bans and ranks
  belong to the old one.
- **Velocity without its secret:** Paper then switches the forwarding off, in
  `config/paper-global.yml` too, and says so once in the server log. The doctor
  shows what is left: a server that checks nobody.
- **Database:** the doctor reads a table and tries to write into it, and then
  takes that back. What it does not see: a single damaged or missing table, and
  that the disk of a database server is full. In the second case the line turns
  yellow as soon as an entry of the audit log cannot be saved.
- **Disk space** is what the disk itself says, for the server, the worlds and
  the plugin folder. If your host gives you a share of a bigger disk, only the
  panel of the host knows how much of it is left. Once it is used up, the
  doctor notices that it cannot write any more.
- **Plugins:** counted are the errors the server itself catches in events and
  tasks while UniversalAdmin is running. **Errors in commands are only in the
  server log**, whoever types them: the server does not report them anywhere
  else. An error a plugin catches and prints itself is not among them either. Errors in the events of an extension
  count as errors of UniversalAdmin. A plugin the server refused to load at all
  does not appear, only the server log says why.
- **Network:** every server compares its own clock with that of the database
  server, so look at the doctor on each of them. A server that was stopped
  normally is not reported. One that vanished is, for a day. Without
  `network.server-name` a server only learns its name when the first player
  joins. Until then its doctor leaves out what was silent before it started,
  because that may be itself.

## The report file

`/admin doctor report`, or the button on the page, writes
`plugins/UniversalAdmin/doctor-report.txt` - made to be attached to an
[issue on GitHub](https://github.com/universaladmin-mc/UniversalAdmin/issues).
It is always in English, and the next report replaces it.

In it are:

- the versions of UniversalAdmin, the server, Minecraft, Java and the system,
  and which kind of database you use
- the lines of the doctor
- every module with its state, and for one that failed the kind of error and
  where in the code it happened
- every plugin with its version
- your settings that are a switch, a duration or one of a few fixed words, and
  the numbers among those of UniversalAdmin itself

Left out are passwords and tokens, the address, port, name and user of the
database, names of servers and players, the text of error messages, numbers in
the settings of extensions, and settings you can write anything into. Of
settings like these the report only says whether you changed them.

**Look through the file before you share it.** It stays on your server until
you send it to somebody.
