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
  then, or no list, nothing is installed and the new list is shown. Within 5
  minutes a second look answers from memory, because GitHub allows 60 requests
  per hour and address, and a look costs one per plugin.
- **A release says which UniversalAdmin it needs in the name of a file:**
  `needs-universaladmin-<version>.txt`, the same way as
  `auto-update-from-<version>.txt`. The list of files comes with the answer
  anyway, so it is known before anybody confirms and before anything is
  downloaded. If the newest UniversalAdmin is new enough, the two are installed
  together, which the list says; otherwise the extension cannot be installed,
  with the reason. A version in that name that cannot be read counts as not
  there. The automatic download follows the same rule.
- **UniversalAdmin first.** An extension that needs it is only put into
  `plugins/update/` after UniversalAdmin is there. If that download fails, the
  extension stays as it is.
- **The downloaded jar is looked at before it is staged.** The server replaces
  the old version before it finds out that the new one does not start. So what
  it would refuse is asked beforehand: the plugin's name (the server goes by
  the name inside the jar), `api-version`, the Java version of the main class
  and the plugins in `depend`.
- **Failures are part of the answer.** A plugin that cannot be checked or
  downloaded does not hold back the others, and staff read why in their own
  language.

## Consequences

- A release without `needs-universaladmin-<version>.txt` is treated as before:
  it is installed, and the extension checks the version itself when it starts
  (`UniversalAdminProvider.supports`). That is so for every release up to now;
  the extensions have to add the file to be covered.
- The other direction is not covered: a new major version of UniversalAdmin
  can be too new for an extension. The extension API stays compatible within
  a major version, and a new major version is marked in the list and never
  downloads itself unless it says that it breaks nothing.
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
- **Confirming with a code or a dialog.** The list and the ten minutes already
  bind the confirmation to what was seen, and the console cannot answer a
  dialog.
