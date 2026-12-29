# 0044 - One Heartbeat per Official Extension

## Status

Accepted (2.6.0).

## Context

The anonymous statistics only said how many servers run UniversalAdmin. With
eight extensions in repositories of their own, nobody knew which of them are
used, and which versions are still around. Up to 2.5 the documentation promised
that nothing is ever said about another plugin on the server.

## Decision

- **UniversalAdmin reports them, not they themselves.** One switch
  (`telemetry.enabled`) covers everything, extensions that were released before
  2.6.0 are counted as well, and no extension needs an HTTP client.
- **A heartbeat of its own for each**, with the same seven fields and nothing
  new. A list of extensions in UniversalAdmin's heartbeat would have been one
  request less, but it would describe a server: the combination of plugins is
  close to a fingerprint.
- **Only official ones**: extensions whose updates come from
  `universaladmin-mc/universaladmin-*` on GitHub. An extension by somebody else
  is none of our business, and its name could be private.
- **Kept apart.** A random id per plugin, times drawn per plugin and never two
  extensions in the same minute. The `User-Agent` is the plugin id, because
  UniversalAdmin's version in it would be an eighth field.
- **The documentation says what this does not hide**: the address the
  heartbeats come from, and that they share the Minecraft version, the Java
  version and the number of slots
  ([telemetry.md](../../user/telemetry.md#official-extensions)).

## Consequences

- The backend leaves ids that start with `universaladmin-` out of its totals.
  UniversalAdmin has already counted that server and its players.
- An extension that switches itself off at the start is not counted, one that
  does not name an update source (`ExtensionManager#updatesFrom`) neither.
- Whoever switched the statistics off before 2.6.0 sends nothing for the
  extensions either.
