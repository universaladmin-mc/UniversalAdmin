# Alerts for staff

UniversalAdmin tells staff things nobody asked for: a new report, a
punishment, a slow server. Everybody on the team chooses for themselves which
of them they want. Until somebody switches one off, they are all on.

`/admin` → **Alerts** has a switch for each: what is on glints, and the name
says "on" or "off". The same in the chat:

| Command | What it does |
|---|---|
| `/admin alerts` | Opens the page |
| `/admin alerts list` | All of them with their state - click one to switch it |
| `/admin alerts <alert>` | Switches it: off if it was on, and back |
| `/admin alerts <alert> on\|off` | Switches it on or off |

Your choice counts for nobody else, survives restarts, and in a
[network](network.md) counts on every server. You need
`universaladmin.menu.open`, and you only see the alerts you have the
permission for.

| Alert | You are told | Permission |
|---|---|---|
| `punishments` | Somebody was punished, or a punishment lifted | `universaladmin.moderation.notify` |
| `freeze-quits` | Somebody left although they are frozen | `universaladmin.moderation.freeze` |
| `notes` | Somebody with [staff notes](modules/moderation.md#staff-notes) joined | `universaladmin.moderation.notes` |
| `alts` | Somebody joined from the address of a banned player | `universaladmin.moderation.alts` |
| `reports` | A new report, with its sound | `universaladmin.reports.view` |
| `open-reports` | How many reports are waiting, when you join | `universaladmin.reports.view` |
| `chat-protection` | A rule of the [chat protection](modules/chat.md#chat-protection) found something | `universaladmin.chat.protection.notify` |
| `performance` | The server is slow or short of memory (if nobody gets it, the console does) | `universaladmin.performance.view` |
| `scheduled-tasks` | A scheduled restart is coming, with buttons to put it off, or a [scheduled task](modules/schedule.md) failed | `universaladmin.schedule.manage` |
| `doctor` | Something is wrong with the server (a red line of the [doctor](doctor.md)), a moment after you join - once per start of the server | `universaladmin.doctor` |
| `updates` | There are new versions of UniversalAdmin or its extensions, all in one message, also when you join | `universaladmin.update.notify` |
| `failed-restores` | An inventory that waited for a player could not be restored | `universaladmin.backups.restore` |

Extensions can add their own; those are called `<extension>:<alert>`.

Some of these can also be switched off for the whole server in `config.yml`,
e.g. `moderation.notify-staff` or `reports.remind-staff-on-join`. Then nobody
gets them, whatever their switch says.

## What has no switch

Some things nobody should be able to miss:

- **The staff ranks are not running.** Nobody is protected from anybody then.
  Everybody with `universaladmin.ranks.view` is told each time they join, until
  it is fixed.
- **An expression of the word list is no longer checked** because it takes too
  long (`universaladmin.chat.protection.notify`).
- **How a restore ended that you asked for yourself.**
- What is about you - a warning, your staff mode - and the staff chat.
