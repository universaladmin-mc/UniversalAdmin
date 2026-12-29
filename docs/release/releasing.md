# Release Process

Short version: **a `v*` tag triggers everything.** `.github/workflows/release.yml`
checks that the tag matches the project version, builds, runs every test,
and publishes:

- a GitHub release with `universaladmin-core-<v>.jar` (+ `.sha256`),
  `universaladmin-velocity-<v>.jar` (+ `.sha256`),
  `universaladmin-bungee-<v>.jar` (+ `.sha256`) and
  `universaladmin-api-<v>.jar` with `-sources.jar` and `-javadoc.jar`,
  `auto-update-from-<version>.txt` for a major version without breaking
  changes ([below](#major-versions-and-automatic-updates)),
  release notes from the matching `CHANGELOG.md` section;
- on the Modrinth project (id `wGP5uSse`): the plugin jar as version `<v>`
  (loaders `paper`, `purpur`; every game version in
  [`supported-versions.txt`](../../supported-versions.txt)), the Velocity
  plugin as version `<v>-velocity` (loader `velocity`) and the BungeeCord
  plugin as version `<v>-bungee` (loaders `bungeecord`, `waterfall`);
- the official extensions are released from their own repositories
  ([Discord](https://github.com/universaladmin-mc/universaladmin-discord),
  [Placeholders](https://github.com/universaladmin-mc/universaladmin-placeholders),
  [Voice Chat](https://github.com/universaladmin-mc/universaladmin-voicechat),
  [TAB](https://github.com/universaladmin-mc/universaladmin-tab)): a `v*` tag there builds
  the extension, attaches its jar (+ `.sha256`) to a GitHub release - where
  UniversalAdmin's update check finds it - and uploads it to its Modrinth
  project. Each needs the `MODRINTH_TOKEN` secret (an organization secret
  covers all of them) - see [Modrinth](#modrinth).
  [Vault](https://github.com/universaladmin-mc/universaladmin-vault),
  [MiniMOTD](https://github.com/universaladmin-mc/universaladmin-minimotd),
  [CoreProtect](https://github.com/universaladmin-mc/universaladmin-coreprotect)
  and
  [WorldGuard](https://github.com/universaladmin-mc/universaladmin-worldguard)
  are on GitHub only for now: a `v*` tag there makes the GitHub release and
  uploads nothing to Modrinth. Their Modrinth projects (`universaladmin-vault`,
  `-minimotd`, `-coreprotect`, `-worldguard`) are drafts until they are
  submitted for review; versions are uploaded there by hand.

Nothing is published if a single test fails.

## Version scheme

[Semantic Versioning](https://semver.org/). The version lives in exactly one
place, `version = "..."` in `build.gradle.kts`; `plugin.yml`, the API and the
extension projects take it from there (`./gradlew -q printVersion`).

| Kind | Example | GitHub | Modrinth | Offered by the update check |
|---|---|---|---|---|
| Stable | `1.0.0`, `1.1.0`, `1.0.1` | release | release | yes |
| Pre-release | `1.1.0-beta.1`, `1.1.0-rc.1`, `1.1.0-alpha.3` | **pre-release** | beta/alpha | no |

From 1.0.0 on, pre-releases are flagged "Pre-release" on GitHub, so
`/releases/latest` - which the in-plugin update check and `/admin update`
read - only ever returns a stable version. (Before 1.0 every alpha was a
normal release on purpose; with stable users that would push alphas to them.)

What a version number promises from 1.0 on:

- **patch** (`1.0.1`): fixes only;
- **minor** (`1.1.0`): new features, fully backwards compatible - including
  the extension API (`universaladmin-api`) and `config.yml` (old files are
  migrated automatically);
- **major** (`3.0.0`): may contain breaking changes, documented under
  "Upgrading" in the changelog.

The minor number stops at 9: after `2.9.x` comes `3.0.0`, whether or not it
breaks anything, because `1.10` reads like a step back from `1.9`. 2.0.0 was
the first such case - it follows 1.10.0 and is compatible with it.

The extension API has the plugin's version without the last number: raise
`UniversalAdminProvider.API_VERSION` together with `version` for every minor
and major release (a test compares the two).

### Major versions and automatic updates

With `update.auto-download` a server installs newer releases on its own, but
only within its major version: whoever runs 1.x does not get 2.0 with
breaking changes over night, they run `/admin update` when they are ready.

A major version *without* breaking changes can say so. Name the oldest
version it may replace in `gradle.properties`, by major version:

```properties
autoUpdateFrom.2=1.0.0
```

The build then writes `build/auto-update/auto-update-from-1.0.0.txt`, and
`release.yml` attaches it to every 2.x release. The update check reads the
version from the asset's **name** (the file is never downloaded): a server on
1.0.0 or newer installs that release on its own, everything older waits for
`/admin update`.

- Keep the line for the whole life of 2.x - a server may skip 2.0 and go
  straight from 1.9 to 2.3. If a later 2.x release needs a manual step for
  servers coming from 1.x, remove it from then on.
- 3.0 has no line of its own, so it is protected without anyone having to
  remember it. Only add `autoUpdateFrom.3` after checking that nothing needs
  a manual step. If 3.0 breaks compared with 1.x but not with 2.x, write
  `autoUpdateFrom.3=2.0.0`.
- Servers with UniversalAdmin 1.10.0 or older do not know the file yet. They
  see the notice about 2.x and need `/admin update` once.
- The official extensions follow the same rule: attach
  `auto-update-from-<version>.txt` to their GitHub release.
- One such file per release. If there are two, the stricter one counts. The same
  goes for the two kinds below.

### Extensions that need a newer UniversalAdmin

An extension whose new version does not start on an older UniversalAdmin
attaches `needs-universaladmin-<version>.txt` to its GitHub release, with the
oldest version it runs on (the one its `UniversalAdminProvider.supports` check
asks for). UniversalAdmin 2.6 and newer reads the asset's **name**: it installs
the extension together with that UniversalAdmin, or not at all, and says so in
`/admin update`. Attach it to every release from then on, not only the first
one. Older versions of UniversalAdmin do not know the file and install the
extension as before.

### Extensions a new UniversalAdmin leaves behind

The other way round, a new UniversalAdmin can be too new for an official
extension that is installed. Name the oldest version that still runs with it in
`gradle.properties`:

```properties
oldestExtension.tab=3.0.0
```

`release.yml` then attaches `needs-universaladmin-tab-3.0.0.txt` to the release.
UniversalAdmin 2.6 and newer reads the asset's **name**: `/admin update` warns
whoever runs an older version of that extension, and `update.auto-download`
leaves this UniversalAdmin to a staff member.

- Only what was tried and does not run belongs there. Without a line the update
  list says nothing, which is not a promise that everything runs.
- Keep the line for the whole life of the major version, a server may skip
  releases.
- It is for the official extensions only. Nobody can know this about the
  extensions of others.

### Extensions that are switched off

An official extension that switches itself off when it starts is updated as
well: UniversalAdmin recognizes it by its plugin name and the package of its
main class (`OfficialExtensions`). A new official extension has to be added to
that list, and neither of the two may ever change.

## Releasing a stable version

1. Make sure `CHANGELOG.md` has the section `## [<version>] - <date>` with
   today's date, and `[Unreleased]` above it is empty.
2. `version = "<version>"` in `build.gradle.kts`.
3. `./gradlew clean build` locally - green.
4. Merge to `main`. (`auto-release.yml` builds and tests again but does not
   release a stable version on its own.)
5. Tag and push:

   ```bash
   git checkout main && git pull
   git tag v1.1.0
   git push origin v1.1.0
   ```

6. Watch the "Release" workflow; afterwards check the GitHub release assets
   and the new version on Modrinth.
7. Start the next cycle: bump to the next version with a pre-release suffix
   (e.g. `1.2.0-alpha`) in a normal commit, and add a fresh `## [Unreleased]`.

## Automatic pre-releases

`auto-release.yml` runs on every push to `main` that touches more than docs
and CI metadata. If the version in `build.gradle.kts` is a plain
`X.Y.Z-alpha` or `X.Y.Z-alpha.N`, it bumps the counter (`-alpha.N+1`), moves
`[Unreleased]` into a dated section, commits `chore: release <version>`,
tags it and calls `release.yml`. Any other version (beta, rc, stable) is
left for the manual steps above. Release commits are recognized and never
trigger another release.

## Modrinth

Every release is mirrored by `Kira-NT/mc-publish` using the `MODRINTH_TOKEN`
repository secret (a Modrinth personal access token with the scopes
"Create versions" and "Write versions" - the second lets the compatibility
workflow add game versions to an existing version). `fail-mode: warn` - a
Modrinth hiccup never fails the GitHub release. The version type
(release/beta/alpha) is derived from the version string.

Project page content (description, gallery, links) is maintained by hand -
see [modrinth.md](modrinth.md) and, for the extensions,
[modrinth-extensions.md](modrinth-extensions.md).

## Compatibility

[`supported-versions.txt`](../../supported-versions.txt) lists every
Minecraft version UniversalAdmin runs on, in Modrinth's naming. It is the
only list: `release.yml` publishes each release for exactly those versions,
and [installation.md](../user/installation.md#supported-versions) points to
it.

`compatibility.yml` keeps it current - every Monday, or by hand (Actions ->
Compatibility -> Run workflow, optionally with one version):

1. finds Paper versions (no pre-releases or release candidates) newer than
   the oldest listed one that the file does not list yet, from PaperMC's
   download API;
2. compiles against that version's API and boots a real Paper server of
   that version with the built jars
   ([`scripts/paper-smoke-test.sh`](../../scripts/paper-smoke-test.sh): all
   modules enabled, a list of console commands, no errors, no missing
   texts);
3. if it passes: adds the version to the newest release-type Modrinth
   versions (plugin, Velocity and both extensions) right away, and opens a pull request from
   `automation/supported-versions` that adds it to the file - merge it so
   the next release lists it too;
4. if it fails: opens an issue "UniversalAdmin does not work on Paper
   <version> yet" with a link to the run.

The same smoke test locally:

```bash
./gradlew build && scripts/paper-smoke-test.sh 26.3
```

The build also compiles against the oldest supported (1.21.7) and the
newest Paper API on every push (`build.yml`, job `api-compat`). Raising
the floor means: change `api-version` in every `plugin.yml`, the first line
of `supported-versions.txt` and the oldest API in `build.yml`, and note it
in the changelog
([ADR 0014](../architecture/decisions/0014-version-compatibility.md)).

## When something goes wrong

- **Tag/version mismatch:** the workflow stops before building. Delete the
  tag (`git push --delete origin v1.1.0`), fix the version, tag again.
- **A test fails:** nothing is published. Fix, merge, tag again.
- **A broken release went out:** never move or reuse a tag. Publish a fixed
  patch version (`1.1.1`) and mention it in the changelog.
