# Doctor

`/admin doctor` looks at your server and says what is wrong with it and what
to do about it. In game it opens a menu page, which is also behind the
**Doctor** button on the [Server page](modules/server.md). From the console it
prints the same as text. You need the permission `universaladmin.doctor`.
Operators have it. No [staff rank](team.md) brings it, so give it to those who
look after the server.

It only looks. Nothing is changed, and nothing is sent anywhere.

- **Red (Problem)** - something does not work, or anybody can get in.
- **Yellow (Hint)** - it works, but you should know about it.
- **Green (OK)** - everything else, in one line. In the menu, move the mouse
  over the green pane for the details.

The worst comes first. Every check has five seconds. One that takes longer or
fails is a yellow line of its own, and the others still answer.

## What it checks

| Check | Red | Yellow |
|---|---|---|
| Database | does not answer, or answers with an error | takes half a second or longer |
| Modules | a module or extension did not start, with the reason: something it needs is missing, its tables could not be set up, it was built for another version, or an error | - |
| config.yml | the file has a mistake and cannot be read | edited, but `/admin reload` is missing; or changed, but only used after a restart |
| Login | `online-mode=false` and no proxy: anybody can join under any name | - |
| Disk space | less than 500 MB left | less than 2 GB left |
| Plugins | an extension of UniversalAdmin is installed but not running | another plugin is not running; a plugin threw errors since the start |
| Network | `network.enabled` with SQLite, which cannot work | a server has been silent for 30 seconds, the versions of UniversalAdmin differ, or the clock is more than 5 seconds off |
| Update | - | a downloaded update waits for the restart |
| Audit log | - | `audit.enabled` is off |
| Permissions | - | several operators and no permission plugin |

Extensions can add checks of their own.

Good to know:

- **Login:** a server counts as behind a proxy if Velocity forwarding is on in
  `config/paper-global.yml` or BungeeCord mode is on in `spigot.yml`.
- **Disk space** is what the disk itself says. If your host gives you a share
  of a bigger disk, only the panel of the host knows how much of it is left.
- **Plugins:** counted are the errors the server catches while UniversalAdmin
  is running, in events, tasks and commands. An error a plugin catches and
  prints itself is not among them. Errors in the events of an extension count
  as errors of UniversalAdmin. A plugin the server refused to load at all does
  not appear, only the server log says why.
- **Network:** every server compares its own clock with that of the database
  server, so look at the doctor on each of them. A server that was stopped
  normally is not reported. One that vanished is, for 7 days.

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
- your UniversalAdmin settings that are a switch, a number, a duration or one
  of a few fixed words

Left out are passwords and tokens, the address, port, name and user of the
database, names of servers and players, the text of error messages, and
settings you can write anything into. Of those the report only says whether
you changed them.

**Look through the file before you share it.** It stays on your server until
you send it to somebody.
