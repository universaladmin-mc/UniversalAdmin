# 0034 - A Copy of the Data Before Every Update

## Status

Accepted (2.0.0). Replaces the earlier note in
[storage.md](../storage.md) that UniversalAdmin makes no copies of its own.

## Context

UniversalAdmin downloads new releases on its own and applies them at the
next restart (`update.auto-download`, on by default). A new version changes
`config.yml` and the database (migrations) when it first starts. Migrations
only go forward: whoever wants to go back to the version before needs the
data from before - and nobody makes a backup right before a restart that
happens to install an update.

## Decision

- **Before the first start of another version** the plugin's data folder is
  copied to `backups/<date>_before-<version>/`: `config.yml`, the language
  files, punishment templates and the SQLite database. It is the first thing
  the plugin does, before a file is completed or a table is changed.
- **What ran last** is in `backups/version.txt`. A folder without it (an
  update from 1.x) counts as another version. The file is
  written only when the copy is complete or not wanted.
- **The database is copied with `VACUUM INTO`** over a connection of its own:
  one consistent state including the `-wal` file, also while it is in use.
- **A `config.yml` with a mistake in it** is copied with everything else; where
  the database is comes from the defaults then. The migrations run on that
  start, too, so it needs its copy just as much.
- **A failed copy does not stop the start.** It is logged as a warning, and
  the next start tries again. Staying offline because a disk is full would be
  worse than an update without a copy. 200 MB are always left free, and what a
  start that was cut off left behind goes before the next copy.
- **Five copies are kept** (`update.backups`, 0 switches it off). Only folders
  the plugin named itself are ever deleted.
- **MySQL/MariaDB is not copied.** The plugin cannot do that well from
  outside the database server, and a half-right backup is worse than none.
  The log says so at every update.

## Consequences

- The first start of a new version takes as long as copying the database
  does - usually well under a second.
- A copy contains what the originals contain: the database password in
  `config.yml`, and data that is deleted later (old audit entries, addresses
  of the alt detection). It has the same place and protection as the
  originals, and the user documentation says so.
- Restoring is by hand and documented ([database.md](../../user/database.md)).

## Alternatives

- **Migrations that can be undone.** Every migration would need a second,
  rarely tested half, and it could not bring back what was deleted.
- **A command for a copy at any time.** Not needed for going back after an
  update, and easy to take for a backup of the server.
- **Copying the old jar too.** Every release stays on GitHub.
