# Audit Log

UniversalAdmin records every administrative change centrally - not as
per-feature logging bolted onto individual modules, but as one shared
pipeline every `Action` runs through automatically. See
[docs/architecture/actions.md#audit-hook](../architecture/actions.md#audit-hook)
for how an action ends up here without its author writing any audit code.

## What gets recorded

Every audit entry (`dev.universaladmin.audit.AuditEvent`) has:

| Field | Meaning |
|---|---|
| id / timestamp | assigned on save |
| actor | who did it (player/console/system/web, with display name) |
| type | the action's id (`namespace:name`), or a free-form category for the rare non-action entry |
| module | the owning module's key (e.g. `players`), if any |
| target | what was acted on (type/id/display name), if the action has a target |
| source | which channel was used: GUI, COMMAND, WEB, API, EXTENSION, SYSTEM |
| success | whether the change actually took effect |
| reason | free text - a kick/ban reason, or why it failed |
| old value / new value | before/after, if applicable |
| world / position | if the change was location-bound |
| summary | a short, human-readable one-line description |
| metadata | small structured extras (flat key/value; see "Metadata" below) |
| correlation id | ties multiple entries to one originating request, if set |

Every field beyond `type`/`actor`/`source`/`summary` is optional - most
entries only fill in a handful of them.

## Successes vs. failures

A successful action is audited by default. A failed one (denied by
permission, invalid input, or an unexpected error) is **not** audited
unless the action explicitly opted in via `ActionDefinition.Builder#auditFailures()` -
this is meant for security-relevant actions (kick/ban/permission changes),
where "someone tried and was denied" is itself worth recording. A
read-only action can opt out of auditing successes entirely via
`.notAudited()` (see `GetPlayerProfileAction`'s registration) so routine
lookups don't fill the log with noise.

## Commands of the team

With `audit.staff-commands: true` the log also has commands of the game and of
other plugins, when somebody of the team (`universaladmin.menu`) types them:

- operators and permissions: `/op`, `/deop`, `/lp` (LuckPerms)
- things and abilities: `/give`, `/item`, `/enchant`, `/loot`, `/effect`,
  `/attribute`, `/clear`, `/xp`, `/gamemode`, `/defaultgamemode`, `/kill`
- the server: `/stop`, `/restart`, `/reload`
- the game's own `/minecraft:ban`, `:kick`, `:pardon`, `:whitelist` -
  UniversalAdmin's commands are actions and in the log anyway

`/minecraft:op` and `/execute ... run op` count as well. What is left out on
purpose: `/setblock` and `/fill` (whoever builds with them would fill the log),
command blocks, the console, and everything that may contain a password -
`/login`, `/register`, `/changepassword` and the like never get into the log. A command
somebody has no right to use is not recorded either: nothing happened. Of a
long command the first 200 characters are kept.

The option is on for new servers. A server that is updated gets it switched
off, with a line in the console: tell your team before you switch it on. In
the log's filter these entries are the area "Commands of the team".

## Metadata

`metadata` is a flat `Map<String, Object>` of `String`/`Number`/`Boolean`/
`null` values only - no nested objects or arrays, and never Java
serialization. Stored as a small hand-written JSON string
(`dev.universaladmin.audit.jdbc.MetadataJson`), not through an external
JSON library (see docs/development/architecture-rules.md's "Dependencies" section). Avoid putting
anything sensitive in metadata (passwords, tokens, full chat logs) - it is
visible to anyone with `universaladmin.audit.details`.

Two kinds of keys are shown in the sentence of an entry instead of its
details: `arg.0`, `arg.1`, ... fill the placeholders of the text, and `number`
(`AuditDetails.NUMBER`, since 2.5) comes behind it as `#1234` - punishments
store theirs there, several separated by commas. If only one punishment was
lifted by its number, the entry has a sentence that says so ("Mod lifted ban #12
of Steve", `.text-number` instead of `.text`): the player may still be banned
because of another one.

## Querying

`AuditService#query(AuditQuery)` supports filtering by actor, target,
action, module, source, success, and a time range, plus pagination -
always async, never blocking the main thread (see
[docs/architecture/threading.md](../architecture/threading.md)).
`AuditService#recent(limit)` is a shorthand for "no filters, newest first".
`AuditService#newest(query, beforeId)` (since 2.5) reads the newest entries
that match, older than the given one, without counting them - what a list to
scroll through needs.

## GUI

Open via `/admin` → **Audit Log** (needs `universaladmin.audit.view`):

- **List**: newest first, page by page back to the first entry there is.
  An entry about a player has that player's head, everything else a symbol
  for its area; what failed is red and says so in its name. Below the
  sentence stands what a value was before and is now ("off → on").
- **Filter** (bottom left): one page with four rows - **who** did it, **to
  whom**, **what** it was about (an area, or only what failed) and **when**
  (today, yesterday, the last 7 days). A name is typed or picked from who is
  online; it may be anyone who ever joined, in network mode on any server.
  Vanished staff are only offered to those who can see them. A click leads
  back to the list, the parts add up, and the button in the list says what is
  set: "Filter: by Sarah_K, yesterday". The one next to it resets everything.
- **Detail**: click an entry (needs `universaladmin.audit.details` - without
  it the row is still listed, just without a detail page) to see who, about
  whom, when and through what, the reason, the value before and after, the
  place, and everything else stored with it. From there it is one click to
  everything by the same person, everything done to the same player and
  everything in the same area.

Entries read in the reader's language: a short title ("Ban") and a
sentence ("Admin banned Notch for 7d: Griefing") from the language files
(`audit.entry.*`, see [ADR 0028](../architecture/decisions/0028-audit-log-in-the-servers-language.md)).
The English summary each entry was saved with stays in the database for
Discord and exports; an entry from before 1.9 shows it, after the name of who
did it, where its sentence would need a value that was not stored then.

An action that switches something stores which way it went, so the log says
"Sarah_K switched vanish on" (entries from before 2.5: "toggled vanish").

Each page is read from the database when it is opened: the 36 entries older
than the last one of the page before. That takes the same time on page 1 and
on page 1000, and entries that arrive while somebody reads do not move the
pages. How many pages there are is not counted.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.audit.view` | op | Open the audit log list |
| `universaladmin.audit.details` | op | Open an entry's detail view (old/new values, metadata) |

## Retention

`audit.retention-days` in `config.yml` (default `0` = unlimited, never
deleted). When set above `0`, `AuditLogModule` runs a cleanup once an hour
(not on every server tick) that deletes entries older than the configured
window via `AuditService#cleanupExpired()`. Disabling the whole Audit Log
*module* (`modules.audit: false`) stops this cleanup task from running at
all, but does not affect whether `AuditService` itself records events -
that is `audit.enabled`, a separate switch. No feature depends on the log:
mutes, displays and extensions work the same with `audit.enabled: false`.

## Database

Backed by the `audit_log` table (see
[docs/architecture/storage.md](../architecture/storage.md)), created by
`AuditSchemaMigration` (version 1) and widened by `AuditSchemaMigrationV2`
(version 2) to the full field set above. Indexed on `occurred_at`,
`(actor_type, actor_id)`, `(target_type, target_id)`, `action_id`,
`module`, and `source` - the dimensions `AuditQuery` actually filters on,
deliberately not more (see `AuditSchemaMigrationV2`'s Javadoc).

## Commands

`/admin audit [player] [page]` shows the newest entries in chat or the
console, with the same sentences as the menu. Pointing at a line in chat shows
the entry's type.

## For extensions

Every entry is also handed to `AuditListener`s
(`ModuleContext#subscribeAudit`) - the official Discord extension uses this
to mirror selected events into a channel.

That does not depend on the log: with `audit.enabled: false`, or when an
entry could not be saved, listeners are told all the same, and the event has
no id. The switch is about what this server *stores*; an extension that
forwards events has its own switch. To send nothing to Discord, turn it off
there.
