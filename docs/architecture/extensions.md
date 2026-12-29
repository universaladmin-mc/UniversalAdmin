# Extensions

Since 1.0, UniversalAdmin has a public, versioned extension API. An
extension is an ordinary Paper plugin that declares
`depend: [UniversalAdmin]` and registers one or more `Module`s - the exact
interface the built-in modules implement. Decision and rationale:
[ADR 0010](decisions/0010-extension-api.md). How to write one:
[docs/extensions/getting-started.md](../extensions/getting-started.md).

## The API boundary

The API is the Gradle project `universaladmin-api` (`api/`). It contains the
interfaces and framework classes an extension compiles against; the core
(`universaladmin-core`, the repository root) contains the implementations
and the built-in modules. Package names are shared - the split is a jar
boundary, not a rename - and the plugin jar ships every API class
unrelocated.

**From 1.0.0 on, everything in `universaladmin-api` follows semantic
versioning**: no breaking change without a major version. Classes that are
only in the core jar (`bootstrap`, `modules.*`, `*.jdbc`, the `Yaml*`
implementations, ...) are internal and may change in any release.
From 2.0 on the API has the version of UniversalAdmin itself (2.1 is the API of
UniversalAdmin 2.1.x); `UniversalAdminProvider.supports("2.1")` tells an
extension at runtime whether it is there.

## What an extension can contribute

| Extension point | API | Registered via `ModuleContext` |
|---|---|---|
| Modules (lifecycle, dependencies) | `Module`, `ModuleDescriptor` | `extensions().register(plugin, module)` |
| Main-menu entries | `ModuleDescriptor.Builder#menu(page, permission)` | descriptor |
| GUI pages | `AbstractGuiPage`, `AbstractListGuiPage`, dialogs, `GuiTextInput` | `registerPage` |
| Player-profile buttons | `PlayerMenuEntry` | `registerPlayerMenuEntry` |
| `/admin` subcommands (+ shortcuts) | `AdminCommand`, `BaseAdminCommand`, `CommandInvocation` | `registerCommand` |
| Actions (authorized, validated, audited) | `Action`, `ActionDefinition`, `ActionExecutor` | `registerAction` |
| Permissions | `PermissionDefinition` | `registerPermission` |
| Settings (shown in the settings GUI) | `SettingDefinition`, `SettingTypes`, `SettingValidators` | `registerSetting` |
| Translations | `MessageBundles`, `MessageService#registerDefaults` | - |
| Database tables | `Migration`, `StorageService`, `Repository`, `Transactions` | `registerMigration` (in `onLoad`) |
| Shared services | `ServiceRegistry` | `registerService` |
| Kinds of scheduled tasks (2.4) | `TaskKind`, `TaskOptions`, `TaskStart` (`dev.universaladmin.schedule`) - what the schedule can do at a fixed time ([ADR 0032](decisions/0032-schedule.md)) | `registerTaskKind` |
| Bukkit listeners | - | `registerListener` |
| Who may act against whom (2.1) | `ActionGuard` - asked before every action against a player ([example](../extensions/getting-started.md#7-example-who-may-act-against-whom), [ADR 0035](decisions/0035-guards-in-the-action-pipeline.md)) | `registerGuard` |
| Observing every action | `ActionEventListener` | `subscribe` |
| Observing every audit entry | `AuditListener` | `subscribeAudit` |
| Notifications | `NotificationService` | - |
| Alerts staff can switch off for themselves (2.5) | `AlertKind`, `StaffAlerts` ([example](../extensions/getting-started.md#9-example-an-alert-with-a-switch), [ADR 0041](decisions/0041-staff-alerts.md)) | `registerAlert` |
| Threading | `TaskScheduler` (`supplyAsync`, `runOnMainThread`, `supplyOnMainThread`) | - |
| Other servers of a network (1.1) | `NetworkService` (`UniversalAdmin#network`): servers, players, messages, moving players - a no-op without network mode | `subscribe`/`unsubscribe` on the service |
| Any known player, network-wide (1.1) | `PlayerDirectory` service, `CommandInvocation#withPlayer` | - |
| Run `/admin` commands for someone outside the game (1.2) | `RemoteCommands` service, `Actor.remote` - the same checks and audit as in game ([ADR 0016](decisions/0016-remote-actors.md)) | - |
| Staff chat bridges (1.2) | `StaffChat` service: send into and subscribe to the staff chat | - |
| Status for displays (1.2) | `PlayerStatus`, `ReportOverview`, `MaintenanceStatus` services (`dev.universaladmin.status`) - from memory, main-thread safe | - |
| Where a player of the network is at this moment (2.5) | `NetworkService#locate` - asks the database, for an action; `player` is up to 5 seconds old, for a list | - |
| Who is vanished elsewhere in the network (1.3) | `NetworkService#vanished(UUID)` - lists and counts shown to players leave vanished players out ([ADR 0019](decisions/0019-network-whitelist-and-vanish.md)) | - |
| Lines of `/admin doctor` (2.5) | `HealthCheck`, `HealthResult` - runs off the main thread with a time limit, `null` for no line, `HealthResult.harmless` for what may be in the report ([example](../extensions/getting-started.md#8-example-a-line-in-admin-doctor), [ADR 0039](decisions/0039-doctor.md)) | `registerHealthCheck` |
| Back up an inventory before emptying it (2.1) | `InventoryBackups` service, `PlayerStatus#ownInventory` - not there while the module is off ([ADR 0030](decisions/0030-inventory-backups.md)) | - |

Every `register*` call undoes itself when the module is disabled - which
happens automatically when the owning plugin is disabled.

## Rules that keep extensions safe

- **Own namespace.** Extension ids use their own namespace
  (`myextension:tickets`); `core` is reserved and refused by the loader.
  Permission nodes, lang keys and table names should carry the same prefix.
- **Same pipeline.** An extension's action runs through the same
  `ActionExecutor` as a built-in one: permission check, validation, audit.
  There is no shortcut for built-ins an extension could not use
  ([ADR 0005](decisions/0005-extension-ready-design.md)).
- **Same process.** An extension runs in the server's JVM like any plugin;
  there is no sandbox. Install extensions you trust, like any plugin.
- **Main thread for registration.** `ExtensionManager#register` must be
  called on the main thread after UniversalAdmin enabled (from the
  extension's `onEnable`). Its migrations run synchronously right then.

## Distribution

Extensions are distributed like any plugin (Modrinth, Hangar, GitHub
releases) and installed by dropping the jar into `plugins/`. A curated list
of extensions is planned - see [ROADMAP.md](../../ROADMAP.md).

## Official extensions

Each has a repository of its own in the
[universaladmin-mc](https://github.com/universaladmin-mc) organization and builds against the published
API like any third-party extension
([ADR 0024](decisions/0024-updates-and-repositories.md)):

- **UniversalAdmin Discord** ([repository](https://github.com/universaladmin-mc/universaladmin-discord)) -
  admin actions in a Discord channel, as a webhook or a bot. User docs:
  [docs/extensions/discord.md](../extensions/discord.md).
- **UniversalAdmin Placeholders** ([repository](https://github.com/universaladmin-mc/universaladmin-placeholders)) -
  PlaceholderAPI placeholders. User docs:
  [docs/extensions/placeholderapi.md](../extensions/placeholderapi.md).
- **UniversalAdmin Voice Chat** ([repository](https://github.com/universaladmin-mc/universaladmin-voicechat)) -
  Simple Voice Chat. User docs:
  [docs/extensions/voicechat.md](../extensions/voicechat.md).
- **UniversalAdmin TAB** ([repository](https://github.com/universaladmin-mc/universaladmin-tab)) -
  TAB's tab list and name tags follow nicks, vanish and staff mode. User
  docs: [docs/extensions/tab.md](../extensions/tab.md).
- **UniversalAdmin Vault**
  ([repository](https://github.com/universaladmin-mc/universaladmin-vault)) -
  money and group on the profile, audited changes. User docs:
  [docs/extensions/vault.md](../extensions/vault.md).
- **UniversalAdmin MiniMOTD**
  ([repository](https://github.com/universaladmin-mc/universaladmin-minimotd)) -
  maintenance in the server list, no vanished players in it. User docs:
  [docs/extensions/minimotd.md](../extensions/minimotd.md).
- **UniversalAdmin CoreProtect**
  ([repository](https://github.com/universaladmin-mc/universaladmin-coreprotect)) -
  block lookups from the profile and from reports, rollbacks with a preview.
  User docs: [docs/extensions/coreprotect.md](../extensions/coreprotect.md).
- **UniversalAdmin WorldGuard**
  ([repository](https://github.com/universaladmin-mc/universaladmin-worldguard)) -
  regions in the menu, who may do what where. User docs:
  [docs/extensions/worldguard.md](../extensions/worldguard.md).
- **Example extension** (`examples/example-extension`) - not for production;
  a complete, commented template that uses every extension point above.
