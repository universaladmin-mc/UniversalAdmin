# Settings

How UniversalAdmin's typed configuration system works, and how a module (or,
later, an extension) registers its own settings. For the end-user-facing
reference (every current default, valid range, description), see
[docs/user/configuration.md](../user/configuration.md).

## Why not `config.getString(...)`

Scattered `FileConfiguration.getString("foo.bar")` calls have no single
place to see what keys exist, no shared validation, and no consistent
fallback behavior when a user typos a value. UniversalAdmin has exactly one
path from `config.yml` to application code: a registered
`SettingDefinition<T>`, resolved through `SettingsService`. Nothing else
reads `config.yml` directly.

## The pieces

| Type | Package | Role |
|---|---|---|
| `SettingKey<T>` | `settings` | Namespaced identifier + the literal dotted path in `config.yml` |
| `SettingType<T>` | `settings` | Parses a raw YAML value into `T` (see `SettingTypes` for the built-ins) |
| `SettingValidator<T>` | `settings` | Extra constraints beyond parsing (min/max, regex, ...) - see `SettingValidators` |
| `SettingDefinition<T>` | `settings` | Key + type + default + description + `requiresRestart` + validator |
| `SettingRegistry` | `settings` | Every registered `SettingDefinition`, keyed by config path |
| `SettingValue<T>` | `settings` | A definition paired with its current resolved value |
| `SettingsService` | `settings` | Runtime access: `get(key)`, `getValue(key)`, `reload()` |
| `YamlSettingsService` | `settings` | The (only) implementation, backed by a Bukkit `FileConfiguration` |

## `SettingKey` namespacing vs. the YAML path

```java
SettingKey<Integer> AUDIT_RETENTION_DAYS = SettingKey.of("core", "audit.retention-days");
```

Two different strings, two different jobs:

- **`configPath`** (`"audit.retention-days"`) is the literal dotted path into
  `config.yml`. It must be globally unique - `SettingRegistry.register`
  throws if two definitions claim the same path, *regardless of namespace*,
  because they'd be fighting over the same line in the same file.
- **`namespace`** (`"core"`) is who owns the setting for registry
  bookkeeping - it is *not* part of the YAML path. Core platform settings
  use `"core"`; a built-in module uses its own
  `ModuleDescriptor.settingsNamespace()`; a future extension would use its
  extension id.

## Registering a setting

```java
registry.register(SettingDefinition.builder(AUDIT_RETENTION_DAYS, SettingTypes.INTEGER, 0)
        .description("How many days of audit history to keep; 0 = unlimited (never deleted).")
        .validator(SettingValidators.intRange(0, 3650))
        .build());
```

- **Default is mandatory** and is itself validated at registration time -
  `SettingDefinition`'s constructor throws `IllegalArgumentException` if the
  default fails its own validator. A setting can never be defined in a
  state where its own default is invalid.
- **`requiresRestart(true)`** for anything that can't safely change while
  the plugin is running (database connection parameters, which built-in
  modules are registered at all). See [Reload](#reload) below.
- Built-in `SettingType`s: `STRING`, `BOOLEAN`, `INTEGER`, `LONG`,
  `DOUBLE`, `DURATION` (accepts `30s`, `5m`, `1h`, `2d`, or a bare number of
  seconds), `STRING_LIST`, and `SettingTypes.enumOf(MyEnum.class)`.
- Built-in `SettingValidator`s: `intRange`/`longRange`/`doubleRange`/`durationRange`,
  `multipleOf`, `matches(regex, description)`, `notBlank`, and `.and(...)`
  to combine two.

## A module registering its own settings

Core settings live in `CoreSettings` (see below); a module registers its
own the same way, in `onEnable`, under its own namespace:

```java
@Override
public void onEnable(ModuleContext context) {
    SettingKey<Duration> cooldown = SettingKey.of(descriptor().settingsNamespace(), "kick-cooldown");
    context.platform().settingRegistry().register(SettingDefinition.builder(cooldown, SettingTypes.DURATION, Duration.ofSeconds(30))
            .description("Minimum time between two kicks of the same player.")
            .build());
}
```

(`SettingRegistry` is reachable the same way every other shared registry is
- through `UniversalAdmin`, handed to the module via `ModuleContext`.) No
built-in module does this yet - only `CoreSettings` (the platform-level
`general`/`database`/`gui`/`audit`/`modules`/`performance`/`maintenance`/`web`
sections) is registered today. This is the pattern for when one needs to.

## Reading a setting

```java
int days = context.platform().settings().get(CoreSettings.AUDIT_RETENTION_DAYS);
```

Never fails: an absent key returns the default; a value that fails to
parse or validate is logged as a warning and *also* falls back to the
default. This is deliberate - see docs/architecture/overview.md - a typo in
`config.yml` should degrade gracefully, not take the server down.

## Reload

`SettingsService.reload()` re-reads `config.yml`, re-runs
`ConfigMigrationRunner` if needed, and re-resolves every registered
setting:

- A changed value for a setting **without** `requiresRestart` is applied
  immediately.
- A changed value for a setting **with** `requiresRestart` is reported in
  `ConfigReloadResult.pendingRestart()` and *not* applied - the old value
  stays live until the next actual restart.

`/admin reload` (see [`ReloadConfigAction`](../../src/main/java/dev/universaladmin/settings/ReloadConfigAction.java)
and [`UniversalAdminCommand`](../../src/main/java/dev/universaladmin/command/UniversalAdminCommand.java))
is the only way to trigger this - never Bukkit's global `/reload`, which
would bypass every plugin's lifecycle on the server, not just
UniversalAdmin's. The action itself runs off the main thread (see
docs/architecture/threading.md) since it's file IO, even though it isn't a
startup-blocking migration.

## Config file versioning

`config-version` at the top of `config.yml` is managed by
`dev.universaladmin.config.ConfigMigrationRunner`, not by hand. A future
schema change to `config.yml` (renaming a key, restructuring a section)
gets a new `ConfigMigration` (mirrors `storage.Migration` for the
database) instead of assuming every user's file already matches the new
shape - see [`ConfigMigration`](../../src/main/java/dev/universaladmin/config/ConfigMigration.java).
Version 1 is the baseline (the runner stamps it into a file that
predates this system entirely). Existing migrations:
`ModuleSettingsLayoutMigration` (2 - module settings moved under their
module, `commands` section) and `NetworkSettingsMigration` (3 - `network`
section, staff tool range 40 -> 128 only if it still was the old
default). A migration only adds or moves keys; a value the server owner
set is never overwritten.

New options need no migration: `ConfigCompletion` adds what a file lacks
from the bundled `config.yml`, comments included. An option that would
change what players or staff can do goes on its list `UPDATE_VALUES` as well -
an existing file then gets it switched off, with a line in the console that
says how to switch it on.

## Localization

`MessageService`/`MessageKey` are unrelated to `SettingsService` in code,
but `general.language` (a `CoreSettings` entry) controls which locale
`YamlLocaleMessageService` reads from. See
[configuration.md](../user/configuration.md#localization) for the
fallback chain and how to add a new locale.

## Changing settings at runtime

`SettingsService#set(path, text)` / `#reset(path)` parse the text with
`SettingType#parseText` (lists are comma-separated), validate it, write
`config.yml` through `ConfigFile` (comments are preserved, edits the owner
made in the file since it was read are taken over first) and
apply the value live - unless `requiresRestart` is set, then it is saved but
reported as pending. If the file cannot be written, the change is taken back
and the caller gets an `UncheckedIOException`. The in-game editor and `/admin settings` call these
only through the audited `core:settings.set` action (`SetSettingAction`).

- `SettingType#format`/`#toYaml`/`#suggestions` define how a value is
  shown, stored and offered for completion; the built-in types implement
  them (durations are stored as `30s`/`5m`/`2h`, enums in lower case).
- `SettingDefinition.Builder#sensitive(true)` marks a secret: masked in the
  GUI and commands, refused by `SetSettingAction`.
- A setting registered after startup (every module and extension setting)
  is resolved from the file on its first read, so its configured value
  applies immediately - no `/admin reload` needed.

