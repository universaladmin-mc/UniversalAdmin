# Settings

Every UniversalAdmin setting - core, every module, and every extension -
can be changed in-game. No more hunting through `config.yml`.

## In-game

`/admin` → **Settings** (`universaladmin.settings.manage`) is sorted by what
you want to do, not by the sections of `config.yml`:

| Row | What is there |
|---|---|
| Important | Language, features on/off, updates, short commands |
| Players & team | Punishments, freezing, vanish & staff mode, alt accounts, reports, chat, chat protection, nick |
| Server | Restart, maintenance, performance warnings, menus, lists, inventory backups |
| For experts | Database, network, audit log, statistics |
| Extensions | One button per extension that has settings |

A button that belongs to a feature you switched off stays where it is, grey,
and says so. **Waiting for a restart** in the top right lists what was
changed but does not apply yet, with the value now and the one after the
restart; a click takes the change back.

Every setting has a name in your language, its value next to it, and below
it what it is for, the default if it is another one, and the path in
`config.yml`:

- **On/off** switches on click: a lime dye is on, a grey one off.
- **Choices** (the language, the type of database) open a list.
- **Everything else** opens a form with the current value. Lists are
  separated by commas or lines: `30m, 1h, 1d`. If something does not fit,
  the form comes back with what you typed and says why. The box **Back to
  the default** is there, too.
- **Right-click** also puts a setting back to its default.

Three changes ask first and say what they mean: **another database** (it
starts empty, nothing is taken along), **switching the audit log off** and
**switching a feature off** (the question says what is gone then). The
settings themselves cannot be switched off in the game, neither here nor with
the command - there would be no way back; `modules.settings` in `config.yml`
does it.

Two entries of `config.yml` are not in the menu because changing them there
would do nothing: `maintenance.enabled` is only what a fresh installation
starts with (maintenance is switched on the Server page), and `web.enabled`
is reserved.

Input that does not fit is rejected with the reason - nothing is written
then.

## Chat and console

```
/admin settings list                       # every section
/admin settings list moderation            # every setting in a section
/admin settings get reports.cooldown
/admin settings set reports.cooldown 2m
/admin settings reset reports.cooldown
```

Tab completion knows every setting path and, for booleans and choices,
every valid value.

## What happens on a change

- The new value is written to `config.yml` - **comments and every other
  key are kept** - and applied immediately.
- Settings that **need a restart** (database connection, features on/off,
  timers) are saved right away but only take effect after the next restart;
  the menu and the command say so.
- **Sensitive** settings (the database password) are never shown and can
  only be changed in the file.
- Every change is recorded in the audit log with the old and new value.

Editing `config.yml` by hand and running `/admin reload` works just as
before.
