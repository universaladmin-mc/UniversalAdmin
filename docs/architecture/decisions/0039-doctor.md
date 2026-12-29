# 0039 - The Doctor: Checks With a Time Limit and a Report of Allowed Things

## Status

Accepted (2.5.0).

## Context

What is wrong with a server is spread over the server log, `/admin status`,
`server.properties` and `config.yml`, and most of it is said once, at the
start. Server owners ask "why does it not work", and whoever helps asks back
for versions, plugins and settings. They then get a screenshot, or a whole
log with addresses in it.

A page that answers this is needed most on the days on which something is
broken: the database hangs, an extension throws. It must work then.

## Decision

- **`/admin doctor`** and a page behind the Server page. Every line is red,
  yellow or green and says what to do. The worst comes first, green ones share
  one line. It only reads: no repairs, and no request to any other server.
- **Checks answer, the page does not ask.** A check returns a `HealthResult`:
  a status, a message key and arguments. So the menu, the console and the
  report show the same, each in its language.
- **Extensions register checks** with `ModuleContext#registerHealthCheck`.
  The `HealthCheckRegistry` behind it is a service, not a method of
  `UniversalAdmin`. A check is a plain blocking method that may throw, and
  `null` means that it does not concern this server. The namespace `core` is
  refused, and whether a line is the core's own depends on where the check
  comes from, never on its id.
- **`HealthResult` is a class with factory methods,** not a record. A record
  cannot get another component without breaking every extension, and a wither
  or another factory can still be added to this one.
- **Every check has its own daemon thread and five seconds.** Not the
  `TaskScheduler`: closing it waits for its work, so a check that hangs would
  hold up the stop of the server. Its virtual threads also share a few carrier
  threads, and one that spins would take one away from the database calls.
  After the limit the thread is interrupted and the line says so. When the
  server stops, `DoctorService#close` ends every wait at once.
- **An interrupt closes files.** A thread that is interrupted while it uses a
  `FileChannel` closes the channel for everybody, and with it an embedded
  database such as H2. SQLite and the MySQL driver do not work like that. The
  Javadoc of `HealthCheck` warns the authors of extensions.
- **A check that is still running is not started again.** Whoever opens the
  page while a check runs waits for the same answer. One that hangs for good
  costs one thread, however often somebody looks.
- **What a check throws is its line,** and once a log entry. That includes
  errors such as `NoClassDefFoundError`, and a text or an argument that cannot
  be shown.
- **The report is built from a list of what may be in it.** Settings appear
  with their value only if their type is closed: a switch, a duration, an enum,
  and a number if the setting is in the bundled `config.yml`. Free text and the
  numbers of extensions, which can be the id of an account, appear as "default"
  or "changed". Marking a setting as sensitive is not enough, because an
  extension can forget it. Exceptions appear as class and position, not with
  their message.
- **Arguments of an extension's check stay out of the report** unless they are
  translated texts or marked with `HealthResult.harmless`. A key without a
  translation stays out, too, because `HealthResult.fail` takes any text, a
  whole sentence included. The core marks its own private ones (`PrivateText`),
  such as the names of servers.
- **Errors of plugins come from Paper's `ServerExceptionEvent`,** which names
  the plugin. The log is not read. They count for 24 hours: a line that stays
  yellow for weeks because of one bad night is not read any more.
- **The database has to show that it can keep something.** An answer to
  `SELECT 1` also comes from a locked file, a full disk or an empty database.
  So the check reads `schema_version`, which every installation has. In SQLite
  it then inserts a row larger than a page and rolls it back, on the only
  connection there is, so nobody can come in between. It waits one second for a
  lock, less than the check has. On a database server an `UPDATE` that matches
  no row is enough to be refused if the user may only read. The space on the
  disk is tried separately, with a small file in the plugin folder, because
  SQLite would only notice at the commit that never comes.
- **`DefaultAuditService` remembers the last entry that could not be saved,**
  until one can be saved again. That is the most frequent write, and the only
  sign that a database server ran full.
- **Green says only what this server knows.** Whether a proxy checks accounts
  is in the config of the proxy, so no line claims it. BungeeCord mode is
  yellow: the server believes the name and the UUID of everybody who reaches
  its port, and it cannot see the firewall in front of it. A login plugin does
  not change that, because it asks for the password of the name only.
- **Staff are told after joining if a line is red** (an `AlertKind`, see
  [ADR 0041](0041-staff-alerts.md)). A server that lets anybody in works fine,
  so nobody would open the page. The checks run for it at that moment, a few
  seconds after the join: an answer from the start of the server could be wrong
  by now. Yellow lines are not told, and everybody is told once per start of
  the server, or the message would be clicked away like any other. Whoever
  leaves within a minute is told again, because on a server with a login plugin
  that may have been a stranger. For the same reason the message only names
  what is red.
- **Admins and owners may see it** among the staff ranks, from
  `ranks.rights-version: "2.5"` on ([ADR 0036](0036-staff-ranks.md)). It names
  servers, plugins and error messages, which helpers and moderators do not need.
- `ModuleManager` keeps why a module failed (`ModuleFailure`).

## Consequences

- The page can take five seconds the first time something hangs.
- A check that ignores its interruption keeps its thread until the server
  stops. That is the fault of the check, and the log says where it hangs.
- The report sometimes hides something harmless, such as an address in a
  setting that would explain the problem. The owner can add it.
- Errors that a plugin catches itself are not counted. Neither are errors from
  before UniversalAdmin was enabled, and errors in commands, typed by a player
  or in the console: those Paper only writes into the log (tried with 1.21.11).
  The event exists for commands that another plugin dispatches. The green line
  says so.
- What the database check does not see: a single damaged or missing table, and
  a full disk of a database server until an audit entry fails.
- Listeners of extension modules are registered in the name of UniversalAdmin,
  so their errors count as its own.
- Free space is what the disk reports. The quota of a host is only noticed once
  it is used up and nothing can be written any more.
- A network server without `network.server-name` has a provisional name until
  the first player joins. Until then it leaves out servers that went silent
  before it started, because one of them may be itself before a crash.

## Alternatives

- **Reading the log for errors.** Finds more, but a line does not reliably say
  which plugin it is from, and the log is the place with the most private data.
- **Leaving out what is on a list of secrets.** One forgotten entry is a token
  in a public issue. A list of allowed things fails the other way round.
- **Uploading the report.** Convenient, but then it is out of the owner's hands
  before they have read it.
- **Asking Modrinth or GitHub whether every plugin is up to date.** Requests to
  other servers are the update check's business, which can be switched off.
- **A second status command.** `/admin status` stays what it is: a few facts.
  The doctor links to it instead of repeating them.
