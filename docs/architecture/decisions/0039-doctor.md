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
  `UniversalAdmin`. A check is a plain blocking method that may throw.
- **Every check has its own daemon thread and five seconds.** Not the
  `TaskScheduler`: closing it waits for its work, so a check that hangs would
  hold up the stop of the server. Its virtual threads also share a few carrier
  threads, and one that spins would take one away from the database calls.
  After the limit the thread is interrupted and the line says so.
- **A check that is still running is not started again.** Whoever opens the
  page while a check runs waits for the same answer. One that hangs for good
  costs one thread, however often somebody looks.
- **What a check throws is its line,** and once a log entry. That includes
  errors such as `NoClassDefFoundError`, and a text or an argument that cannot
  be shown.
- **The report is built from a list of what may be in it.** Settings appear
  with their value only if their type is closed: a switch, a number, a
  duration, an enum. Free text appears as "default" or "changed". Marking a
  setting as sensitive is not enough, because an extension can forget it.
  Exceptions appear as class and position, not with their message.
- **Arguments of an extension's check stay out of the report** unless they are
  numbers or translated texts. The core marks its own private ones
  (`PrivateText`), such as the names of servers.
- **Errors of plugins come from Paper's `ServerExceptionEvent`,** which names
  the plugin. The log is not read.
- `ModuleManager` keeps why a module failed (`ModuleFailure`).

## Consequences

- The page can take five seconds the first time something hangs.
- A check that ignores its interruption keeps its thread until the server
  stops. That is the fault of the check, and the log says where it hangs.
- The report sometimes hides something harmless, such as an address in a
  setting that would explain the problem. The owner can add it.
- Errors that a plugin catches itself are not counted. Neither are errors from
  before UniversalAdmin was enabled.
- Listeners of extension modules are registered in the name of UniversalAdmin,
  so their errors count as its own.
- Free space is what the disk reports. Quotas of a host are not visible.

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
