# Reports

Players report rule-breakers with **`/report <player> <reason>`**; staff get
a clickable notification right away and handle reports in a GUI. No
external plugin needed.

## For players

```
/report Griefer123 broke my house near spawn
```

- Everyone may report (`universaladmin.reports.create`, granted to all by
  default - revoke it to disable reporting for a group).
- You cannot report yourself, and reports are rate-limited: one every
  `reports.cooldown` (default 60s) and at most `reports.max-open-per-player`
  (default 3) open at a time. Staff with `universaladmin.reports.bypass-limits`
  are exempt.
- The reason needs at least `reports.min-reason-length` characters (default 3).
- When staff close your report you get a short thank-you message
  (`reports.notify-reporter`) - in a network on whichever server you are. If
  you are offline then, you read it at your next join, together with anything
  else that waited for you (see [Warnings for somebody who is
  offline](moderation.md#warnings-for-somebody-who-is-offline)). It quotes what
  you wrote and never says who handled it or what staff noted.

UniversalAdmin stores where the reporter stood, so staff can teleport to the
scene later.

## For staff

- **Notification:** everyone with `universaladmin.reports.view` sees
  `[Report #12] Alice reported Bob: ... [View]` plus a short sound
  (`reports.notify-sound`). Click **[View]** to open the report. Whoever does
  not want them switches them off for themselves: `/admin alerts reports off`
  ([Alerts for staff](../alerts.md)).
  Staff without `universaladmin.nick.see` read the [nick](nick.md) of a player who
  has one, whether that player was reported or wrote the report.
- **On join:** staff are reminded how many reports are open
  (`reports.remind-staff-on-join`).
- **List:** `/admin` → **Reports** - the open ones, whoever waits longest
  first. Below: **all open ones**, **mine**, **not taken yet** and **closed
  ones, too**, each with its number. The name of an entry says how long it has
  been open or who handles it: `#9 Alina_B - open for 11h`.
- **A report** has everything on one page, every button always in the same
  place:
  - the reported player with what is in force against them (click: their
    profile), the reason with time, server and place, the reporter with how many
    reports they have filed and how many of those were confirmed, other
    reports about the same player, and their history, notes and second accounts;
  - the way there: **to where it was reported**, **to the player**, their
    **inventory**, **bring to me** - in a network also from another server. The
    menu closes, a line in chat leads **back to the report**;
  - the same **punish row** as on the profile. If you punish the reported player,
    the report asks once whether that settles it; the punishment becomes the note;
  - what can be done with the report itself, see below;
  - the arrows at the bottom go through all open reports.
- **Handling** (`universaladmin.reports.manage`):
  - **Take it** - the others see who is on it. **Put it back** when somebody
    else should. Taking over from somebody asks first, and they are told;
  - **Give to ...** - somebody on the team who is on this server gets the report
    and is told;
  - **Comments** - what whoever goes on with it should know. Only staff read
    them;
  - **Resolve** / **Reject** - with an optional note; then comes the next open
    report that nobody else handles. Whoever closes a report first decides:
    someone who had it open meanwhile is told it is closed. The reporter hears
    what came of it, with the reason they wrote - not with the name of the
    player, who may have been nicked;
  - a report about **yourself** you can read, but somebody else has to handle
    it, and nobody can give it to you. Owners and operators are excepted -
    nobody is above them (see [Staff ranks](../team.md)).
- **Profile:** every player profile has a **Reports** button listing all
  reports about that player - and one back to the report you come from.
- **Chat/console:** `/admin reports [open|all|view <id>|claim <id>|release <id>|assign <id> <player>|comment <id> <text>|resolve <id> [note]|reject <id> [note]]`.

Every report and every status change is audited, so the audit log shows who
handled what.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `reports.cooldown` | `60s` | Time between two reports of the same player (`0s` = off) |
| `reports.max-open-per-player` | `3` | Open reports per reporter (`0` = unlimited) |
| `reports.min-reason-length` | `3` | Minimum reason length |
| `reports.notify-sound` | `true` | Sound for staff on a new report |
| `reports.remind-staff-on-join` | `true` | Open-report reminder on join |
| `reports.notify-reporter` | `true` | Tell the reporter when the report was closed, at the next join if they are offline. In a network the server the reporter is on decides: where it is off nobody is told, and the answer waits for a server that tells it |
| `modules.reports` | `true` | Switch the whole module off (restart) |

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.reports.create` | everyone | `/report` |
| `universaladmin.reports.view` | op | See reports, notifications, reminder |
| `universaladmin.reports.manage` | op | Everything under "Handling", teleports |
| `universaladmin.reports.bypass-limits` | op | No cooldown/limit |

## Database

`ua_reports` (migration 1009): reporter, target, reason, status
(`OPEN`/`CLAIMED`/`RESOLVED`/`REJECTED`), handler, note, location,
timestamps. `ua_report_comments` (migration 1 of `core:reports`): the comments. The cooldown itself is kept in memory and resets on restart.
