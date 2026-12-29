# 0032 - Schedule: Registered Kinds of Tasks at Wall-Clock Times

## Status

Accepted (2.4.0). Builds on [ADR 0002](0002-action-system.md),
[ADR 0010](0010-extension-api.md), [ADR 0013](0013-network-mode.md),
[ADR 0023](0023-dialog-forms.md) and
[ADR 0028](0028-audit-log-in-the-servers-language.md).

## Context

Most servers run two or three small plugins for things that happen at fixed
times: automatic messages, the nightly restart, clearing dropped items. They
are set up in YAML with cron expressions or tick counts, know nothing about
each other, and leave no trace of what ran and why it did not.

UniversalAdmin can already do nearly all of these things - on a click. What
is missing is a clock.

The difficult parts are not the actions but the times: daylight saving time,
a system clock that jumps, a server that was off, a restart that must not
happen twice, and a network of servers sharing one database.

## Decision

- **A task is a name, a plan, a kind and its options.** The plan is one of four:
  every N minutes or hours, daily, on weekdays, once. No cron expression
  anywhere: what the four cannot say is rare, and an owner who reads "every
  Monday and Friday at 04:00" knows it is right.
- **The time calculation is a pure class** (`PlanCalculator`): a plan, an
  instant and a zone in, the next instant out. Plans are wall-clock times:
  - a time skipped in spring runs as much later as the clock was moved, and
    two times that become the same run once;
  - a time that exists twice in autumn runs the first time only;
  - intervals count from midnight, so they do not depend on when the server
    started and all servers of a network agree on them. Those that divide an
    hour go on through the repeated hour, longer ones do not run twice.
- **The planned time is stored before the run begins** (`last_planned`). The
  next run is always later than that, so a restart in the middle of a
  countdown, a crash or a clock set back by a minute never repeats a run. A
  planned time that lies further ahead than a countdown is long - a clock
  that was wrong - is ignored.
- **Planning again forgets nothing.** The next run is counted from the last
  tick, not from now: tasks are read again every minute in a network, and a
  run whose time came in the half second before would be lost - on a server
  with steady ticks at the same point every minute, and so every time.
- **What staff is told is what happens.** After skipping or postponing, no
  run is earlier than the answer said, however often and in which order it is
  done; a test tries random sequences. Skipped times therefore have one
  generous limit for every plan (60 days) instead of one taken from the
  interval, which forgot the first of two skipped runs. What goes beyond it
  is refused with the reason.
- **No catching up.** A run more than a minute late is left out; "once" is
  allowed five minutes, also across a downtime, and is marked as missed
  after that. Restarting at noon because the server was off at 04:00 is
  never what anyone wanted. What stops the server (`TaskKind#stopsServer`)
  has not even those five minutes, and is not due in the first five minutes
  after a start.
- **One run of a task at a time.** A run that is due while the last one is
  still going on is left out. A countdown that never says it is over is given
  up five minutes after its moment, any other run after a day - a kind with a
  mistake costs its own runs, not the task forever.
- **A change during the countdown moves tonight's run, it does not drop it.**
  The state before the run began is kept until the countdown is over; an
  edited task is planned again from there. Switching off and deleting stop
  the countdown first and store afterwards: a database that hangs must not
  restart the server somebody just told to stay up. Changes of one task are
  stored one after the other, and a task another server deleted is reported
  as gone instead of coming back.
- **A restart happens at the planned time**; the countdown begins as much
  earlier as its first warning. Restart and stop use the Server module's
  countdown (`ServerLifecycleService`), which now takes its own warnings and
  measures real time instead of ticks - on a lagging server 15 minutes were
  longer than 15 minutes. If another countdown is running, a planned one asks
  again every second until its moment: somebody who calls off their own
  restart at 03:50 has said nothing about the one of 04:00.
- **What a task does is a registered `TaskKind`** (API): id, name, icon, the
  fields of its form, a sentence about it, and how it runs. The module that
  can do something registers the kind: Server the announcement, restart, stop
  and maintenance, Chat the clearing of the chat, Performance the clean-up,
  Worlds the world settings, Schedule itself the console commands. The
  schedule knows none of them, and an extension adds "back up the world" the
  same way (`ModuleContext#registerTaskKind`).
- **Kinds do their work with actions.** `TaskStart#run` goes through
  `ActionExecutor` with the plugin itself as actor, so the action's own checks
  and audit entry apply. It is `ActorType.AUTOMATIC` and not `SYSTEM`:
  somebody planned the task, and the [staff ranks](0036-staff-ranks.md) have a
  say in what an extension's kind does to a player - or an admin could plan
  against the owner what they may not do. No built-in kind acts against a
  single player. Restart and stop are countdowns
  of the Server module. Announcements go to `NotificationService` directly:
  the entry "ran the scheduled task" says everything a second one would.
- **The options of a task are a map of texts** (`TaskOptions`), stored as
  JSON. The kind reads them from its form, checks them and turns them into
  the input of its action; the schedule stores and compares them.
- **A task whose kind is not registered stays**: its module is off, or its
  extension was removed. The menu says so, it has no next run, it cannot be
  switched on or started, and it goes on when the kind is back. If the kind
  goes away while its countdown runs, the countdown is called off.
- **Clean-ups only remove what comes back**: items, orbs, arrows, monsters.
  The manual entity clear offers every type, after a preview and a
  confirmation; a schedule has neither, and an hourly "all entities" would
  take livestock, chest minecarts and holograms. For the same reason it keeps
  monsters that would never despawn, which the manual clear removes and
  counts in its preview. Those that only picked something up are an option:
  they are what fills mob farms, and they carry what players lost.
- **No detour around permissions.** Creating, changing, switching on and
  running a task needs `schedule.manage` and the permissions its kind names
  for these options (`TaskKind#permissions`, which has no default: a kind
  that forgot it would be a way around them). So does postponing: the restart
  of 04:00 at 20:00 is another restart. Stopping things - switching off,
  deleting, skipping - needs only `schedule.manage`. Staff is asked at that
  moment, not at every run: a task goes on when its creator leaves.
- **Rights on one server are no rights on the others.** A network has one
  schedule and permissions per server; an operator of the build server could
  otherwise restart all of them. Whatever is done to a task that runs on
  another server or on every server takes `schedule.network`, which nobody
  has by default - stopping things included, since switching off the restart
  of the lobby is a decision about the lobby. A kind can name more for "every
  server" (`TaskKind#permissionsEverywhere`), as maintenance does. The rule
  is in `TaskRules`, asked by the actions; menu, form and chat buttons only
  leave out what it would refuse.
- **Kinds come from extensions, so the schedule asks them through `Kinds`.**
  Every answer that is missing or an exception is replaced by one that does
  no harm and logged once, not every second, with the name of the plugin it
  comes from. "Exception" is every `Throwable`: Kotlin throws checked ones
  nobody declared, and a single one while the tasks were being read would
  leave the server without any.
- **Staff gets the buttons they may use.** The message at the start of a
  countdown goes to everyone with `schedule.manage`, "postpone" only to those
  who could plan such a task. The commands behind the buttons carry the
  planned time (`@<seconds>`): everybody on the team has the same buttons, and
  a second click on "skip" would otherwise leave out tomorrow's restart, too.
- **A failure is told to those nobody else tells.** A planned run, or a
  countdown whose end nobody waits for, that fails is reported to staff with
  `schedule.manage`, through the topic `core.schedule.failed` on every server
  of a network. The outcome travels as text key and values, so everyone reads
  it in their language. The same reason is repeated after an hour at the
  earliest: a task every minute must not fill the chat. A run by hand answers
  whoever started it.
- **The audit log holds the whole task**, before and after: a name and a plan
  do not say that it makes somebody an operator. Nothing is shortened, since
  the command that matters may be the last of twenty; the menu shows the
  beginning and prints the rest on a click.
- **The last ten runs are part of the state**, one JSON column of the same
  row. They are only shown, never searched or counted, are written together
  with everything else about a run, and need no cleaning up; the audit log
  is the place for more. "The countdown began" and how it ended are one run,
  and a night of "nobody online" is one, too.
- **Console commands are off** until `schedule.console-commands` is set in
  config.yml. The setting is sensitive: the menu shows it but cannot change
  it, so nobody can go from "may edit settings" to "has the console". It is
  checked again at every run.
- **In a network every server runs its tasks itself.** A task belongs to one
  server or to all; the definition is shared, the state (last run, skipped,
  postponed, which text is next) is one row per task and server. Nothing is
  elected, locked or handed over: a restart has to happen on each server
  anyway, and an announcement is sent to the players of that server only, so
  no player sees it twice. A change is announced on the topic
  `core.schedule`; servers also read the tasks again every minute in case
  the message is lost.
- **Without network mode a shared database means shared tasks.** The servers
  have no names to tell them apart, so each runs everything and reads the
  tasks again every minute. An id per server only for this would be a second,
  half network mode; the menu says how it is instead.
- **Skip and postpone are per server**, because the countdown they belong to
  is. Editing or switching off a task is for all.
- **The state belongs to the server's name**, so a server has to know it from
  the start: `NetworkService` keeps the name the proxy told, together with
  the port - a copied server folder on another port does not take it over.
- **The tables have a numbering of their own** (`Migration#namespace()` is
  `core:schedule`, versions from 1), like those of an extension. A migration
  that fails takes the schedule with it, not the plugin.

## Consequences

- One list shows what the server does on its own, when it does it next, and
  how it went the last ten times.
- The `ua_schedule_state` row is written once per run - for a message every
  minute one small write per minute. A run that was left out because nobody
  was online is written only when that is news.
- Servers of a network with different time zones or clocks run a
  network-wide task at different moments. The documentation says to set the
  same zone.
- Intervals that do not divide a day (every 5 hours) start over at midnight.
  The shortest gap a plan is checked for is the one before midnight: "every 61
  minutes" is refused for a restart, 23:23 and 00:00 being 37 minutes apart.
- `ServerLifecycleService#schedule` has a second form with a duration, own
  warnings and a listener; a cancelled countdown is reported to whoever
  started it.
- A plan or options this version cannot read (written by a newer one) leave
  the task out with a line in the log; it is not deleted.
- The id of a kind and the names of its options are stored, so they cannot
  change.
- With a module switched off, its kinds are missing from "New task" instead
  of being shown as unavailable.

## Alternatives

- **Cron expressions.** Powerful and unreadable; the people this is for look
  them up on a web page and still get the weekday wrong. Another plan type
  can be added later.
- **Fixed delays** ("20 minutes after the last run"). Drift with every
  restart, and no two servers agree.
- **One server of the network runs network-wide tasks** and tells the others.
  Needs a leader, an answer to the leader being off, and still every server
  has to do the work.
- **Catching up missed runs.** Right for a backup, wrong for messages,
  clean-ups and restarts, which are all there is.
- **A closed list of kinds in this module.** That was the first draft: one
  class called the internals of four other modules, and extensions had no way
  in.
- **A task that runs any registered action.** Extensions could take part
  without a line of code, but inputs of actions are Java objects without a
  form, a sentence or a stored shape.
- **Typed fields the schedule turns into a form.** Every kind of field needs a
  counterpart in the API; `GuiForm` already has them.
