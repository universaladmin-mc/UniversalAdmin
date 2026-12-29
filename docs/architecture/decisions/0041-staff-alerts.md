# 0041 - One Place Decides Who Gets Which Alert

## Status

Accepted (2.5.0).

## Context

Staff are told things nobody asked for: a new report, a punishment, a slow
server, an update. Each of these had its own loop over the players online with
its own permission check, in nine modules. The only way not to be told was to
lose the permission, and with it what the alert is about: whoever looks after
the server's performance was told of every report, or could not open the
reports.

## Decision

- **An alert is an `AlertKind`**: an id, a permission, a name, a description
  and an icon. Whoever sends one names the kind
  (`NotificationService#notifyStaff(AlertKind, Notification)`), not the people.
- **`StaffAlerts` is the one place that decides who gets it**: everybody with
  the permission of the kind who has not switched it off for themselves. Where
  a text differs per reader, or somebody has just joined, the module asks
  `receivers` or `wants` and decides nothing itself. A test fails when a module
  sends to a permission.
- **Default is everything on**, for every kind there is and every one to come.
  Only what somebody switched off is stored (`ua_alerts_off`, namespace
  `core:alerts`): a new kind reaches everybody without a migration, and an
  update makes nobody miss anything.
- **The switch counts for one person and every server** that shares the
  database. Everybody's choices are in memory, since an alert goes to a whole
  team at once. A change is written first and counts then; the other servers
  hear of it over the network and read that person again, and once more when
  somebody joins.
- **No permission of its own.** Everybody who may open the menu may choose
  among the kinds they have the permission for, and sees no others - neither
  does the action behind the page and the command. It changes nothing for
  anybody else, so it is not in the audit log either.
- **When in doubt, tell.** Before the choices are read, without the database
  or without the module everybody is told everything.
- **What nobody may miss has no kind**, and therefore no switch. It goes to a
  permission (`notifyStaff(PermissionNode, ...)`) or to one person:
  - *The staff ranks did not start.* Nobody is protected from anybody then,
    and it was only in the console. Everybody who may see the ranks is told
    after joining, each time.
  - *An expression of the word list was switched off* because it takes too
    long. The list blocks less than its owner believes.
  - *What somebody asked for themselves*: how a restore they ordered ended -
    also with the alert for failed restores switched off, which is for the
    others.
  - *What is about the reader*: their own punishment, their staff mode, their
    warnings. And the staff chat, which is a conversation.
- **Settings for the whole server stay** (`moderation.notify-staff`,
  `reports.remind-staff-on-join`, ...). They say whether there is an alert at
  all, the switch whether one person wants it.

## Consequences

- An extension registers its kind with `ModuleContext#registerAlert` and gets
  the switch on the page and in the command. One that sends to a permission
  as before goes on reaching everybody with it, and has no switch.
- The id of a kind is stored with everybody's choice. Renaming one switches it
  on again for everybody.
- Choices of people who left the team and of extensions that were removed stay
  in the table: a line each, and they count again if somebody comes back.
- The reports are the only alert with a sound. It belongs to the alert: whoever
  switches off the text does not hear it either.
