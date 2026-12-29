# 0043 - Updates Are Shown First

## Status

Accepted (2.6.0). Changes how `/admin update` works in
[0024](0024-updates-and-repositories.md); the targets, the jar by name and the
automatic downloads stay as decided there.

## Context

`/admin update` downloaded a new version of UniversalAdmin and of every
extension at once. Nobody saw beforehand what that would be, a new major
version included, and there was no way to take only one of them.

Since the extensions have their own releases, one of them can also need a newer
UniversalAdmin than the one that is installed. Nothing noticed that before the
restart: the new extension switched itself off then, and the version that
worked was gone.

## Decision

- **Look, then confirm.** `/admin update` shows every plugin with its
  installed and new version, a link to the release notes and a mark for a new
  major version. `/admin update confirm [plugin]` installs. The menu page
  (`/admin` -> Server -> Updates) runs the same two actions.
- **What was shown, or nothing.** The list is remembered per person for 10
  minutes. A confirmation asks GitHub again; if there is another release by
  then, or no list, nothing is installed and the new list is shown. So it is if
  the jar was uploaded again under the same version: GitHub gives every upload
  another id. Within 5 minutes a second look answers from memory, because GitHub
  allows 60 requests per hour and address, and a look costs one per plugin.
- **A release says which UniversalAdmin it needs in the name of a file:**
  `needs-universaladmin-<version>.txt`, the same way as
  `auto-update-from-<version>.txt`. The list of files comes with the answer
  anyway, so it is known before anybody confirms and before anything is
  downloaded. If the newest UniversalAdmin is new enough, the two are installed
  together, which the list says; otherwise the extension cannot be installed,
  with the reason. A version in that name that cannot be read counts as not
  there, and of two such files the stricter one. The automatic download follows
  the same rule.
- **A release of UniversalAdmin says which extensions it leaves behind**, the
  same way: `needs-universaladmin-tab-<version>.txt` means that older versions
  of that extension do not run with it. The list then warns whoever has one, and
  says whether the update of the extension is in the list, too. It is a warning,
  staff may have reasons; only the automatic download does not take such a
  release. Without the file the list says nothing. A guess from version numbers
  would be wrong most of the time, because a new major version usually breaks
  nothing.
- **An extension that is switched off is in the list as well**, marked as that.
  All official ones first look for what they need and switch themselves off
  before they name their repository, so UniversalAdmin has to know them: by the
  plugin's name and the package of the main class, both unchanged since their
  first release. A plugin that is only called the same is left alone, and so is
  one that named another repository since the start, which makes it somebody's
  own version. What UniversalAdmin only recognized is never downloaded without a
  confirmation. Extensions by others still need `updatesFrom`, which counts
  while they run.
- **UniversalAdmin first.** An extension that needs it is only put into the
  update folder after UniversalAdmin is there. If that download fails, the
  extension stays as it is.
- **What waits for the restart is shown as that, whatever GitHub says by now.**
  The restart installs it, also if its release is gone. The list, the notice for
  staff and the console then say that it was probably withdrawn. It can be
  replaced by the older version that is offered, but never on its own, and not if
  an extension that waits as well needs the newer UniversalAdmin.
- **One download at a time, with an end.** Whoever confirms meanwhile is told so
  instead of waiting. Every request has a limit for its time and its size: the
  timeout of the JDK's client ends with the headers of an answer.
- **The downloaded jar is looked at before it is staged.** The server replaces
  the old version before it finds out that the new one does not start. So what
  it would refuse is asked beforehand: the plugin's name (the server goes by
  the name inside the jar), `api-version`, the Java version of the main class
  and the plugins in `depend`. The version in the jar has to be that of the
  release, or the same update would be offered again after every restart. The
  automatic download does not fetch a jar again that it had to refuse.
- **Only complete files lie in the update folder, and one per plugin.** The
  server takes everything in there that is a plugin, whatever it is called. A
  download is written in a folder below it and moved when it is complete. If
  somebody else put a jar of the same plugin there, nothing is installed until it
  is gone; it is not ours to delete.
- **Failures are part of the answer.** A plugin that cannot be checked or
  downloaded does not hold back the others, and staff read why in their own
  language. The entry in the audit log names them, too. An automatic download is
  an action of its own (`core:update.download`), so it is in there as well, with
  UniversalAdmin as the actor.

## Consequences

- A release without `needs-universaladmin-<version>.txt` is treated as before:
  it is installed, and the extension checks the version itself when it starts
  (`UniversalAdminProvider.supports`). That is so for every release up to now;
  the extensions have to add the file to be covered.
- Whether a new UniversalAdmin is too new for an extension is only known if
  somebody found out and wrote it into `gradle.properties`
  (`oldestExtension.<name>`), and only for official extensions. For the others
  the extension API stays compatible within a major version, and a new major
  version is marked in the list and never downloads itself unless it says that
  it breaks nothing.
- An extension the server did not even load is not in the list, because the
  server does not know it either: that happens if a plugin in its `depend` is
  missing. No update would change that.
- A version somebody made of an official extension, with its name and package but
  switched off before it named a repository, looks like the official one. The
  list links to the official release, and nothing happens without a click.
- `ApplyUpdateAction` takes the name of a plugin now and refuses to run without
  a list. A scheduled console command `admin update` only prints the list;
  `update.auto-download` is what updates a server without anybody looking.

## Alternatives

- **A line in the jar's `plugin.yml`.** Closer to the code, but only readable
  after downloading several megabytes: the list could not say it, and the
  confirmation would come too early. With automatic downloads every check would
  fetch the jar again.
- **A JSON file next to the jar.** One more request per plugin and look, from
  the same 60 per hour, for a single version number.
- **Comparing the installed extensions with the API in the new jar.** It would
  find removed methods for everybody's extensions, but only after downloading
  the jar, and it says nothing about behaviour that changed.
- **Confirming with a code or a dialog.** The list and the ten minutes already
  bind the confirmation to what was seen, and the console cannot answer a
  dialog.
