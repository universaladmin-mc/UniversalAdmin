# Schedule

Things the server does on its own at fixed times: messages in the chat, a
nightly restart, clearing dropped items, maintenance on Sunday night. All of
it is set up in the menu - no cron syntax, no file to edit. Why it works the
way it does: [ADR 0032](../../architecture/decisions/0032-schedule.md).

Open it with `/admin` → **Schedule** or `/admin schedule`
(`universaladmin.schedule.view`).

## A first task

An empty page offers three ready-made tasks - a click shows them filled in,
you change what you like and create them:

- **Nightly restart** - every day at 04:00, with warnings from 15 minutes on.
- **Tips for players** - every 20 minutes one of three tips in the chat.
- **Remove dropped items** - every hour, players are warned 30 seconds before.

For anything else click **New task** and answer two questions: *What should
happen?* and *When?*

## What a task can do

| Task | Options |
|---|---|
| **Announcement** | In the chat, as a title or in the action bar. One text per line, with MiniMessage colours; several texts take turns or come at random. Only from a number of players on, with a sound if you like. In a title, `\|` separates title and subtitle. |
| **Restart**, **Stop** | At the planned time, after a countdown with your own warnings, such as `15m, 5m, 1m, 10s` |
| **Maintenance** | On (and kick players without access) or off - usually two tasks |
| **Clear chat** | As with `/admin chat clear`: staff keep their history |
| **Clean up** | Dropped items; items, experience orbs and arrows; monsters; or both - in one world or all. What always stays: see [below](#clean-up). Players can be warned before. |
| **World settings** | Time, weather, difficulty - in one world or all |
| **Console commands** | Up to 20 commands. Off until you allow them, see [below](#console-commands). |

Extensions can add more. A task needs the module or extension that does the
work: with `modules.performance: false` there is no clean-up to choose.
(Announcement, restart, stop and maintenance belong to the Server module.)
Tasks that exist already are kept: the menu says **Does not run**, and they go
on as soon as the module or extension is back.

An announcement nobody would see - nobody online, or fewer players than you
asked for - is left out, and the next one says the text that was due.
Vanished staff do not count. Announcements come from the server: a locked
chat, slow mode and the [chat protection](chat.md#chat-protection) do not
stop them, and your own Discord address in one is no advertising.

## When

- **Again and again** - every so many minutes or hours, up to 24 hours,
  counted from midnight: every 30 minutes is 00:00, 00:30, 01:00 ... An
  interval that does not divide the day starts over at midnight: every 5
  hours is 00:00, 05:00, 10:00, 15:00, 20:00 and 00:00 again. If that last
  gap is too short for the task, the form says so.
- **Every day** at one or more times
- **On certain weekdays** at one or more times
- **Once** on a date at a time

Times are typed the way people write them: `4:00`, `16.30`, `4 pm`, `16 Uhr`,
several with a comma.

The times are those of your server's clock. If that is not the time you live
in - many hosts run on UTC - set `schedule.time-zone`, for example to
`Europe/Berlin`. The form shows what time it is now, so a wrong zone is
easy to see.

**Daylight saving time** needs no attention: 04:00 stays 04:00. A time that
does not exist on the night the clocks go forward (02:30) runs an hour later,
one that exists twice in autumn runs once.

**Runs are not made up for.** If the server was off at 04:00, the restart of
that night is simply left out. A task planned **once** still runs when the
server comes back within five minutes; after that it is marked as missed.
This also goes for switching maintenance off: if the server restarts during
the maintenance, plan it at least five minutes after the restart, or the
server stays closed until the next time.
Restart and stop are never made up for, and none is due in the first five
minutes after a start: a server that comes back at 03:59 does not go down
again at 04:00. Planning a single restart within those five minutes is
refused, and the answer names the earliest possible time; for a repeated one
the answer says when it runs first.

## The page of a task

A click on a task shows what it does, when it runs next, and the last ten
runs on this server: when each of them was and how it went - with the reason
if it failed or was left out. Runs left out one after the other for the same
reason, because nobody was online, are one line. What does not work right
now is grey and says why. From there:

- **This task: on / off** - pause a task without losing it (also with a right
  click in the list). The answer in the chat has an **[Undo]**.
- **Run now** - once, right away; the plan stays as it is. A restart starts
  its countdown.
- **Skip the next run** - for example tonight's restart, only this time. It
  asks first, because a skipped run does not come back. While the countdown is
  running the same button stops it, without a question. The answer names the run that comes instead; skip again to leave that one out,
  too. This goes up to 60 days ahead - for longer, switch the task off.
- **Postpone** - by 30 minutes or an hour, only the next run
- **What happens**, **When it happens** - the two forms again. If somebody else
  changed the task while you had the form open, on this server or on another one,
  nothing of yours is saved: you are told and see the task as it is now
- **Delete** - after a confirmation

A task that is changed while its countdown is running stops that countdown
and starts it again by its new settings: tonight's run is not lost. Switched
off or deleted, it stops at once.

If a run takes longer than the time to the next one - a backup every hour that
needs 70 minutes - the next one is left out.

## When a task fails

It never stops the others, and it runs again at its next time - planned for
**once**, it is over. Staff with
`universaladmin.schedule.manage` who are online read which task failed and
why, in a network on every server and with the name of the one it happened
on. A task that keeps failing for the same reason says so about once an hour,
not every minute. Whoever clicked **Run now** gets the reason as the answer,
and nobody else is told.

Who was not online finds it in the list, in red. Whoever does not want these
messages, nor the one [before a restart](#restarts), switches them off for
themselves: `/admin alerts scheduled-tasks off` - see
[Alerts for staff](../alerts.md).

## Restarts

The restart happens **at** the planned time, and the warnings come before it:
with `15m, 5m, 1m, 10s` and 04:00, players read the first one at 03:45. The
longest warning is the length of the countdown.

When a countdown of a minute or more begins, staff with
`universaladmin.schedule.manage` get a message with buttons: **[Skip]**,
**[+30 min]** and **[+1 h]** - the last two only for those who may restart the
server themselves (`universaladmin.server.restart`). The buttons belong to
this one run: whoever clicks second reads that it was already called off or
postponed, and by whom. Postponed, the countdown
stops and starts again before the new time. `/admin server cancel` works as well.

If the server is restarted by hand during the countdown, that was the
restart of that night - it is not done a second time.

There is one countdown at a time. If somebody started another one, the task
waits: once that one is called off, the task begins with the time that is
left, and players are told. If it is still running at the planned time, there
is no second restart: the task counts as [failed](#when-a-task-fails), and
staff are told.

**Does your server start again by itself?** Paper starts a new server only
with a restart script, usually `./start.sh`. Another one is set with
`settings.restart-script` in `spigot.yml`, since Paper 26.4 with
`watchdog.restart-script` in `config/paper-global.yml`. Without
one, a restart is a stop, and your host or your start script has to start the
server again - most hosts do. The form and the task's page say so when there
is no script.

## Clean-up

Nobody looks before a scheduled clean-up, so it only takes what comes back by
itself. Always staying are:

- animals, villagers, boats, minecarts and holograms - they are no choice,
- everything named, tamed or leashed, and the types in
  `performance.entity-clear.protected-types`,
- monsters sitting in a boat or minecart, as iron farms need them, and items
  nobody can pick up, as shop plugins show them,
- bosses and monsters that never spawn again (shulkers, elder guardians,
  piglin brutes, evokers, vindicators), and all zombie villagers,
- monsters that would never despawn: bred ones, and those a plugin or a map
  has put there.

A monster that **picked something up** never despawns either, and in a mob
farm exactly these pile up - zombies holding rotten flesh. They stay as well,
unless you switch off *Keep monsters that picked something up* in the task.
Before you do: the zombie that ran off with a player's sword goes with it.

[Entity Clear](performance.md#entity-clear) by hand can remove more. It shows
first what would go.

## Console commands

A task that runs console commands can do everything the console can, so it is
off until whoever runs the server allows it - in `config.yml`, not in the
menu:

```yaml
schedule:
  console-commands: true
```

Creating, changing, switching on or running such a task needs
`universaladmin.schedule.commands` as well. One command per line, without
`/`. When the setting is switched off again, the tasks stay but fail with
that reason.

## Commands

| Command | What it does |
|---|---|
| `/admin schedule` | The menu; the list from the console |
| `/admin schedule list` | Every task with its plan and its next run |
| `/admin schedule info <task>` | What, when, last run |
| `/admin schedule run <task>` | Run it now |
| `/admin schedule enable\|disable <task>` | Switch it on or off |
| `/admin schedule skip <task>` | Leave out the next run, or stop its countdown |
| `/admin schedule postpone <task> <time>` | Move the next run, e.g. `30m`, `1h` (1 minute to 1 day) |
| `/admin schedule delete <task> confirm` | Delete it |

`<task>` is the number (`#3`) or the name with dashes for spaces
(`nightly-restart`); tab completion offers the names. Tasks are created and
changed in the menu only.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.schedule.view` | op | See the tasks |
| `universaladmin.schedule.manage` | op | Switch off, delete and skip tasks, everything else together with the permission below; the messages about a coming restart and about a task that failed |
| `universaladmin.schedule.commands` | op | Tasks that run console commands (also needs the setting) |
| `universaladmin.schedule.network` | nobody | In a [network](#in-a-network): everything with tasks of other servers and of every server |

Creating, changing, switching on, postponing and running a task also needs
the permission for what it does - for a restart
`universaladmin.server.restart`, for a clean-up
`universaladmin.performance.entity-clear` and so on. The schedule is no way
around a permission somebody does not have. Stopping something - skip, switch
off, delete - needs only `manage`, as long as the task runs on this server
only.

With [staff ranks](../team.md), moderators see the tasks, admins plan them, and
owners also plan console commands and tasks on other servers - after an update
[once you say so](../team.md#give-more-or-less). What a task does to a player,
which only extensions offer, is refused if that player has a rank.

**A task belongs to the server, not to whoever created it.** It goes on when
that person loses the permission or leaves the team; the task's page says who
it was. Look through the list when someone leaves.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `schedule.time-zone` | `""` | The zone all times are in, e.g. `Europe/Berlin`. Empty: the server's own |
| `schedule.console-commands` | `false` | Allow tasks that run console commands. Only in `config.yml` |
| `schedule.audit-announcements` | `true` | Record scheduled announcements in the audit log. Everything else is always recorded |

All of them apply without a restart, after `/admin reload` if you edit the
file.

## In a network

With [network mode](../network.md) a task belongs to **one server** or to
**every server** - the form asks. Permissions are a matter of each server,
and an operator of the build server must not be able to restart all the
others. So without `universaladmin.schedule.network`, which nobody has by
default, staff plans, changes, runs, skips and deletes tasks of the server
they are on and no others; the list shows them all. Maintenance on every
server also takes `universaladmin.server.maintenance.network`. The console of
any server may do everything.

Every server runs its tasks itself:

- A task for every server runs once on each of them. An announcement reaches
  the players of that server, so nobody reads it twice.
- **Run now**, skipping and postponing count for the server you are on - the
  lobby can restart while the event server waits. The buttons say so. To
  change it everywhere, edit the task or switch it off.
- A server without `network.server-name` learns its name from the proxy when
  the first player joins, and remembers it. Until it knows it for the first
  time, tasks for one server wait, and the menu says why.
- Tasks can be changed from any server; the others take it over within
  seconds.
- Set the same `schedule.time-zone` on every server.

### One database, but no network mode

Servers that share a MySQL or MariaDB database without `network.enabled` do
not know of each other. **Each of them runs every task**, the nightly restart
too, and nobody can choose one server - the form, the page of the task and the
answer when you save it say so. A change reaches the others within a minute.
They also share the notes about the last run: a run you skip on one server may
be left out on another one that is restarted before it. For tasks of a single
server, switch on [network mode](../network.md) on all of them, or give each
server a database of its own.

## Audit log

What staff do - create, change, delete, switch, run, skip, postpone - is
recorded under their name. For a task that was created, changed or deleted
the entry holds all of it: every command and text, when, and on which server,
and for a change also what it was before.

What the schedule does is recorded as **UniversalAdmin**: one entry says that
the task ran - with a countdown, when that begins -, and what it did has its
own like the same action by hand (the clean-up, the maintenance ...). A
restart, a message and console commands have the first one only.
