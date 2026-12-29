# Anonymous Usage Statistics (Telemetry)

UniversalAdmin can, at regular intervals, send a very small, anonymous
message ("heartbeat") for itself and one for each of its official extensions.
This document **fully** describes what is transmitted, what is explicitly not
transmitted, how often it happens, and how to turn it off.

> **New in 2.6.0:** the heartbeats for the official extensions. Up to 2.5
> UniversalAdmin only reported itself, and this document promised that nothing
> is said about any other plugin. What is sent now, and what still is not, is
> under [Official Extensions](#official-extensions). `telemetry.enabled: false`
> switches both off.

The rule behind it: **nothing is collected that isn't documented here.** A
new field in the heartbeat and a change to this document are the same
change - the test
`TelemetryPayloadTest#sendsNoFieldBeyondTheSevenDocumentedOnes` fails if
someone adds a field.

## Current Status: Active By Default

Every heartbeat goes to `https://telemetry.0nicki.de/v1/telemetry` - the
official `nicki41-telemetry` instance, a separate project. This endpoint is
fixed in the plugin itself, not a config value: `config.yml` only ever
decides on/off (`telemetry.enabled`), never where a heartbeat goes. A
default install sends the heartbeat described below there automatically;
`telemetry.enabled: false` stops it entirely, for the extensions as well, see
"Turning It Off" below.

The wire format is generic - `pluginId`/`pluginVersion` rather than a
UniversalAdmin-specific field name - because `nicki41-telemetry` is a shared
backend any of nicki41's plugins can report to, not a UniversalAdmin-only
one. Nothing about that changes what's collected.

## Purpose

Four questions should become answerable - and only those:

1. **How many installations are active?** I.e. is continued development
   worth it, and how fast does a release spread.
2. **How many players in total are online across these servers?** An
   aggregated number across all installations.
3. **How do versions distribute?** UniversalAdmin, Minecraft, and Java
   version - the basis for deciding what still needs to be supported.
4. **How many servers use each official extension?** (since 2.6.0) Which of
   them are worth more work, and which versions of them are still around.

Not the purpose: identifying, comparing, publicly listing, or ranking
individual servers. There is no server list and no way to build one from the
data (see below - no address and no name is ever transmitted).

## Exactly What Is Transmitted

A heartbeat is an HTTP POST with exactly this JSON body - seven fields,
nothing more:

```json
{
  "pluginId": "universaladmin",
  "installationId": "0123456789abcdef0123456789abcdef",
  "pluginVersion": "1.0.0",
  "minecraftVersion": "1.21.4",
  "javaMajorVersion": 25,
  "onlinePlayers": 17,
  "maxPlayers": 100
}
```

| Field | Meaning | What it's for |
|---|---|---|
| `pluginId` | `"universaladmin"`, or the repository name of an official extension, e.g. `"universaladmin-tab"` | which plugin this heartbeat counts |
| `installationId` | 128 random bits, another one for every plugin, see below | Merges two heartbeats from the same installation, so "active installations" doesn't just mean "requests received" |
| `pluginVersion` | version of the plugin in `pluginId` | version distribution |
| `minecraftVersion` | e.g. `1.21.4` | which Minecraft versions still need support |
| `javaMajorVersion` | e.g. `25` | whether raising the Java requirement would strand installations |
| `onlinePlayers` | count only | aggregated "Players Online" total |
| `maxPlayers` | server slot count | scale for that number |

Technically unavoidable, as with any HTTP request: the sending server's IP
address is known to the receiving endpoint at the transport layer. It is
**not part of the payload**, is not used as an identifier, and is not stored
with a heartbeat - see "Open Items" below for what the service does with it.
The request's `User-Agent` header repeats `pluginId` and says nothing else.

### Official Extensions

Since 2.6.0 each official extension that is running gets a heartbeat of its
own, with the same seven fields and nothing else. Official means that the
extension tells UniversalAdmin that its updates come from a repository of the
GitHub organization [universaladmin-mc](https://github.com/universaladmin-mc)
whose name starts with `universaladmin-`. UniversalAdmin sends the heartbeat, so
this also covers extensions that were released before 2.6.0, and one switch turns
all of it off.

**Never reported:** extensions by anybody else, also somebody's own version of an
official one that names no repository or another one, and every other plugin on
the server. There is no list of plugins in any heartbeat.

No heartbeat says which others come from the same server:

- Every plugin has a random installation id of its own. The ids are not derived
  from each other. That they belong together is only written in
  `installation-id.yml` on your server.
- Every plugin has times of its own: the first heartbeat of an extension comes
  6 to 36 minutes after the start, the later ones every 30 to 45 minutes, drawn
  separately for each and to the millisecond.
- A heartbeat names no other plugin, and not the version of UniversalAdmin.

What this cannot hide, so that you can decide for yourself:

- They come from the same address (see above).
- They carry the same Minecraft version, Java version and number of slots, and
  about the same number of players online.
- They begin and end together: after an update to 2.6 all of a server's
  extensions report for the first time within half an hour, and when the server
  is switched off, all of them stop.

Somebody with access to the database of the backend could guess from that which
of its rows are the same server, the easier the more unusual your values are.
They would still not know which server it is.

### Two Fields Deliberately *Not* Sent

Both were considered and dropped under the minimalism principle:

- **Paper build string** (`git-Paper-123 (MC: 1.21.4)`): doesn't answer any
  of the three questions above beyond what `minecraftVersion` already
  answers, but would be a finer-grained distinguishing mark.
- **Client timestamp**: the backend's own receipt time is the authoritative
  time anyway (see "What 'Active Server' Means"), and a clock on a foreign
  server can't be trusted. A field that adds nothing reliable isn't sent.

### What Is Explicitly Never Transmitted

- Server IP, hostname, domain, port, MOTD, server name
- Player names, player UUIDs, player IP addresses
- Chat messages, executed commands
- World names, coordinates, world sizes
- which other plugins are installed. The only plugins that are ever named are
  UniversalAdmin and, since 2.6.0, its official extensions, each in a heartbeat
  of its own
- File contents, database contents, audit log entries, configuration values
- Hardware characteristics, MAC addresses, serial numbers, machine
  fingerprints
- OS username, absolute file paths

The player count is exclusively a number. There is no way to reconstruct a
player identity from it.

## The Installation ID

- One for UniversalAdmin and, since 2.6.0, one for each official extension.
- Generated **once** - on the first start where telemetry is enabled, for an
  extension with its first heartbeat.
- 128 bits from `SecureRandom`, represented as 32 hex characters. **Not**
  derived from IP, MAC address, hardware, hostname, server address, file
  path, or player data - from nothing at all. Pure randomness.
- Deliberately not in UUID string format, so it can never be confused with a
  player UUID in any log or database.
- Lives in `plugins/UniversalAdmin/installation-id.yml` and stays the same
  across restarts.
- If the file is deleted, a new id is created on the next start. The old
  installation is then no longer attributable; a backend would simply stop
  counting it once its activity window (see below) expires.
- Anyone who doesn't want the id to follow a server copy just deletes the
  file when copying the plugin folder. That's exactly why it isn't in
  `config.yml`.

## Interval

- The **first** heartbeat arrives at the earliest around 5 minutes after a
  successful start (plus a random component) - never during startup. For an
  extension the random component is up to a whole interval.
- After that: every `telemetry.interval` (default 30 minutes, minimum 5
  minutes, maximum 24 hours), **plus a random extra of up to half that
  value**. With default configuration, that's roughly every 30-45 minutes.
- The random extra (jitter) is drawn fresh for every interval, so many
  servers don't send in lockstep - e.g. after a shared outage.

## Failure Behavior

Telemetry is the least important thing this plugin does, and it behaves that
way:

- Never runs on the Paper main thread. Player counts are read on the main
  thread (that's main-thread state), the request itself runs on a background
  thread - see [docs/architecture/threading.md](../architecture/threading.md).
- Short timeouts (5s connect, 10s total).
- No retry, no queue, no caching. A lost heartbeat is lost.
- An endpoint outage has **no** effect on the server or on any plugin
  functionality.
- No log spam: the first failure per server run is a single warning,
  everything after that is `FINE` only.
- Endpoint responses are discarded, never parsed. A backend can't instruct
  the server through this channel.
- Redirects (HTTP redirects) aren't followed: a relocated endpoint would
  need a plugin update, not an automatic chase to a different host.

## Turning It Off (Opt-out)

In `plugins/UniversalAdmin/config.yml`:

```yaml
telemetry:
  enabled: false
```

Then `/admin reload` (or a server restart). With `enabled: false`:

- no request of any kind, including no "necessary" or "essential" one,
- none for an extension either,
- no payload is even built,
- no installation id is generated or read,
- no timer runs. (After an `/admin reload` the one that is running goes on until
  the restart, and sends nothing.)

`telemetry.enabled` is read fresh from configuration on **every** heartbeat.
An `/admin reload` with `enabled: false` stops statistics immediately, no
restart needed. If the server was started with them off, switching them on needs
one.

The full settings overview is in [configuration.md](configuration.md).

## What "Active Server" Means

For a future backend, the semantics are recorded here so later numbers aren't
misleading:

- **Active installation** = a unique `installationId` that sent at least one
  valid heartbeat within the **last 24 hours** (counted from server-side
  receipt time).
- **Not** the total count of installation ids ever seen. Presenting a
  lifetime count as "active servers" would simply be wrong.
- **Players Online** = the sum of `onlinePlayers` from the **most recent**
  valid heartbeat of each active installation. Not the sum of all heartbeats
  in a time window (that would count the same player dozens of times).
- An extension has numbers of its own. The totals over all plugins leave the
  extensions out: UniversalAdmin has already counted that server and its players.

That makes numbers like this possible later:

```
UniversalAdmin Network
Active Servers: 1,284
Players Online: 18,492
```

Individual servers are not publicly listed - there's no data for that
either.

## Implementation

| Class | Responsibility |
|---|---|
| `InstallationIdentity` / `InstallationIdentityStore` | generating and persisting the id |
| `TelemetryPayload` | the heartbeat, exactly as it goes over the wire |
| `TelemetryEnvironment` / `PlayerCounts` | the payload's inputs |
| `TelemetryClient` | interface; `HttpTelemetryClient` (JDK HTTP client) and `NoOpTelemetryClient` (disabled) |
| `TelemetryService` | builds and sends a heartbeat; enforces the guarantees above |
| `ExtensionTelemetry` / `CountedExtension` | the heartbeats of the official extensions: which, when, with which id |
| `TelemetryScheduler` | interval, jitter, lifecycle; asks `ExtensionTelemetry` when the next extension is due |
| `TelemetryBootstrap` | wiring at startup, two outcomes (off / active); owns the fixed endpoint constant |

All under `dev.universaladmin.telemetry`, no new dependency (the HTTP client
and the JSON encoder come from the JDK, or are six lines). The tests under
`src/test/java/dev/universaladmin/telemetry` make zero real network requests.

## Open Items

Stated honestly rather than claiming compliance:

- **There is no published privacy policy yet** for `nicki41-telemetry`
  itself. This document describes the technical implementation on the
  UniversalAdmin side; it is not a legal guarantee and not a statement
  about GDPR compliance.
- **Retention**: the service keeps the *latest* heartbeat per installation id and
  deletes an installation 90 days after its last one. The history consists of
  totals per plugin and hour, in which no single installation can be found.
  Addresses are not stored, and there is no access log. The service keeps them in
  memory for about a minute, so that nobody can flood it, and the web server in
  front of it may write one into its error log if a request fails. The numbers are
  public:
  [telemetry.0nicki.de](https://telemetry.0nicki.de/?plugin=universaladmin).
- **Opt-in instead of opt-out** was deliberately not chosen - the default is
  `enabled: true`, so a fresh install reports to `nicki41-telemetry` unless
  a server owner turns it off (see "Turning It Off" below).
- **Modrinth** may require disclosing telemetry in the project description,
  depending on the rules in effect at the time - see
  [../release/modrinth.md](../release/modrinth.md).
