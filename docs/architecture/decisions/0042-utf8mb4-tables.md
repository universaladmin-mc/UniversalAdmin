# 0042 - Tables That Store Every Character

## Status

Accepted (2.5.0).

## Context

None of the tables from before 2.0 named a character set, so on MySQL/MariaDB
they took the one of the database. Before MySQL 8 and MariaDB 11.6 that is
`latin1` for whoever did not choose one, and `utf8` (three bytes, no emojis)
for many who did. With strict SQL mode, the default for years, such a table
refuses the whole row for one character it does not know. A ban with an emoji
in its reason was not saved, and on `latin1` neither was one in Russian or
Polish; its audit entry and the message to the other servers of a network were
lost the same way.

## Decision

- **A check at every start, not a migration.** A migration runs once and is
  done. This has to be tried again: after the missing `ALTER` right was
  granted, after a backup held the table, after a start that was cut off. It
  must not end the start when it fails, which a migration of the shared
  numbering does. And a new table needs it, too, whichever migration creates
  it. Asking costs two short queries on the schema.
- **It is also the one place that gives new tables their character set.** It
  runs right after the migrations, when they are empty. Naming it in every
  `CREATE TABLE` instead would mean changing released migrations, and a new
  installation on an old database would fail at an index that is too long
  where it works today.
- **Only UniversalAdmin's own tables, by name** (`Utf8mb4Tables.OWN`). The
  tables from before 1.0 have no prefix, and `ua_` could be somebody else's.
- **The collation of the same name:** `latin1_swedish_ci` becomes
  `utf8mb4_swedish_ci`. Names and ids compare and sort as before, also between
  upper and lower case. The default collation of `utf8mb4` treats more letters
  as the same, and it differs between database versions. If there is none of
  that name: `utf8mb4_bin` for one that tells upper and lower case apart, else
  `utf8mb4_unicode_ci`, which every version has. Two keys that would become
  the same leave the table as it was.
- **`staff_mode_snapshots` and `ua_staff_snapshots` get the same one.** Versions
  up to 2.4 read them in one `UNION`, and two collations of `utf8mb4` in it are
  an error: staff on a server that is not updated yet would not get their
  inventory back. From 2.5 on they are read one after the other, because the
  tables can also differ for other reasons, such as a restored backup.
- **One server at a time** (`GET_LOCK`), but not with the lock of the
  migrations: a server that waits for that one for two minutes does not start.
  Whoever does not get this lock within 10 seconds goes on without.
- **A big table only while it stays in use.** Most databases copy the table
  and let others read, but not write, meanwhile: about 6 seconds for 128 MB of
  audit log (some 200 000 entries), 32 seconds for a million entries (650 MB).
  Above 128 MB the conversion therefore asks for `LOCK=NONE`, which MariaDB
  can since 11.2 and others refuse at once. Then it is left to the owner. The
  audit log is the only table that gets this big, and it has the fallback
  below.
- **At most 5 seconds of waiting for a table.** Everybody else queues up
  behind an `ALTER` that waits, for example for a running `mysqldump`.
- **Strict SQL mode for the conversion:** it fails rather than change a text.
- **What cannot be converted still takes every row.** `StorableTextDataSource`
  writes a refused row once more with `?` for what the table does not know.
  The database replaces it, since it knows its character sets best. Only for
  UniversalAdmin's own tables, whose keys are ids and names in plain letters:
  `?` in the key of an extension could make two entries one.

## Consequences

- The first start of 2.5 takes a second longer on MySQL/MariaDB, more with a
  big audit log. Later starts take some 30 ms.
- Other servers of a network can keep running, whichever version they have.
  Logins and bans work meanwhile; an audited action is answered once its audit
  entry is written, so an answer can be late by as long as the audit log is
  converted.
- `TEXT` columns become `MEDIUMTEXT`: the database makes room so that nothing
  can be cut off.
- Converting needs the space of the table once more on the disk of the
  database while it runs. If there is not enough, the table stays as it was.
- An import (`/admin import`) writes its rows in batches, which are not
  repeated: with an unconverted table it fails as a whole on a character the
  table does not know, and says so. Nothing is imported then.

## Alternatives

- **`ALTER DATABASE`** changes the default for the tables of every other
  plugin in it, and not one that exists.
- **A shorter text or an error message for the staff member** instead of `?`:
  the ban is what matters, and whoever types it is not the one who can change
  the database.
- **Repeating a refused row for every connection:** only databases with an
  unconverted table need it, and the others should not pay for it.
