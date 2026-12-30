# Writing an extension

An extension adds features to UniversalAdmin - its own `/admin` commands,
GUI pages with a main-menu button, buttons on player profiles, audited
actions, settings that show up in the settings GUI, database tables. It is a
normal Paper plugin; UniversalAdmin does the wiring.

The fastest start is to copy
[`examples/example-extension`](../../examples/example-extension): a command, a
page with a main-menu button, a button on the player's profile, an audited
action, a setting and a scheduled task, in about 300 lines.

## 1. Build setup

Java 21 bytecode, Paper 1.21.7 or newer - like UniversalAdmin itself, so
your extension runs on every version UniversalAdmin supports (compile with
Java 21 or `options.release.set(21)`). Add the API as a `compileOnly`
dependency (it is provided at runtime by the UniversalAdmin plugin jar):

```kotlin
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://jitpack.io")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.7-R0.1-SNAPSHOT")
    compileOnly("com.github.universaladmin-mc.UniversalAdmin:universaladmin-api:v2.5.0")
}
```

Alternatives if you prefer:

- the plugin jar from Modrinth's Maven:
  `maven("https://api.modrinth.com/maven")` +
  `compileOnly("maven.modrinth:universaladmin:2.5.0")`,
- or `universaladmin-api-2.5.0.jar` (with sources and javadoc) from the
  [GitHub release](https://github.com/universaladmin-mc/UniversalAdmin/releases),
  added via `compileOnly(files("libs/universaladmin-api-2.5.0.jar"))`.

Take the oldest version that has everything you use: your extension then runs
on that one and every later one of the same major version. Never shade the API
into your jar.

## 2. plugin.yml

```yaml
name: MyExtension
version: '1.0.0'
main: com.example.myextension.MyExtensionPlugin
api-version: '1.21.7'
depend: [UniversalAdmin]
```

`depend` makes Paper enable UniversalAdmin first.

## 3. Register your module

```java
public final class MyExtensionPlugin extends JavaPlugin {
    @Override
    public void onEnable() {
        UniversalAdmin ua = UniversalAdminProvider.find().orElse(null);
        if (ua == null) {               // UniversalAdmin failed to start
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        MessageBundles.register(this, ua.messages(), "en_US", "de_DE");
        ua.extensions().register(this, new TicketsModule());
    }
}
```

When your plugin is disabled, UniversalAdmin disables your module and
removes everything it registered.

## 4. The module

```java
public final class TicketsModule implements Module {

    static final ModuleId ID = ModuleId.of("tickets", "tickets");

    @Override
    public ModuleDescriptor descriptor() {
        return ModuleDescriptor.builder(ID, "Tickets")
                .description("Support tickets")
                .icon(new GuiIcon("writable_book", "Tickets"))
                .menu(TicketsPage.ID, TicketPermissions.VIEW)   // main-menu button
                .build();
    }

    @Override
    public void onLoad(ModuleContext context) {
        context.registerMigration(new TicketsMigration());     // tables: onLoad only
    }

    @Override
    public void onEnable(ModuleContext context) {
        context.registerPermission(...);
        context.registerSetting(...);
        context.registerAction(ActionDefinition.builder(new CloseTicketAction(...))
                .permission(TicketPermissions.CLOSE)
                .module("tickets")
                .auditSummary(in -> "Closed ticket #" + in.id())
                .build());
        context.registerCommand(new TicketsCommand());
        context.registerPage(new TicketsPage(context.platform()));
        context.registerPlayerMenuEntry(new TicketsProfileButton());
    }
}
```

## 5. The rules that matter

- **Logic lives in actions.** A command or GUI click parses input and calls
  an action (`CommandInvocation#run`, `GuiActions.run`); the action does the
  work. That gives you permission checks, validation and audit for free,
  and makes the same logic usable from every frontend.
- **Say what happened.** Return `ActionResult.success(value, key, args...)`
  with a precise message ("Ticket #12 closed", not "Done.") - then
  `CommandInvocation#run(id, input)` and `GuiActions.runAndReport(...)`
  show exactly that text. See the `GreetAction` in the example extension
  and [actions.md](../architecture/actions.md#success-messages---the-action-says-what-it-did).
- **Never block the main thread.** Database work goes through
  `TaskScheduler#supplyAsync`; Bukkit API calls back through
  `runOnMainThread`/`supplyOnMainThread`. `JdbcPlayerNoteRepository` in the
  core is a compact example of an async repository.
- **No hard-coded texts.** Use `MessageKey`s with your own prefix
  (`tickets.closed`) and ship `lang/en_US.yml` in your jar. String arguments
  are escaped automatically, so player input can never inject formatting.
- **An error costs your button, not the menu** (since 2.5). If your
  `PlayerMenuEntry`, `StatusToggle` or main menu button throws, it is left out
  or shown in grey, whoever clicks it is told that it does not work, and the
  cause is in the server log once. Do not rely on it: check in `visible(...)`
  whether another plugin that you need is there.
- **Own namespace everywhere:** module/action/page ids (`tickets:...`),
  permission nodes (`tickets.close`), lang keys, table names
  (`tickets_...`).
- **Tables on MySQL/MariaDB:** end your `CREATE TABLE` with
  ` CHARACTER SET utf8mb4`. Without it the table takes the character set of
  the database, often `latin1`, and refuses a row with an emoji in it.
  UniversalAdmin converts its own tables, never yours - see
  [storage.md](../architecture/storage.md#character-set).

## 6. Useful hooks

- `context.subscribeAudit(event -> ...)` - every audited admin action, from
  every module, in one uniform shape (`AuditEvent`), for describing what
  happened. The Discord extension is built on this. It also works on a server
  that stores no audit log; `event.id()` is `null` then.
- `context.subscribe(event -> ...)` - raw `ActionEvent`s (executing,
  executed, failed) including the input and the result, for reacting to what
  happened.
- `context.registerGuard(...)` (2.1) - a say in who may act against whom, see
  [below](#7-example-who-may-act-against-whom).
- `context.platform().services().get(SomeService.class)` - services other
  modules published, e.g. the Reports module's `ReportService`.
- `ua.network()` - the other servers of a Velocity/BungeeCord network
  (`servers()`, `players()`, `player(name)`), messages between servers
  (`publish(topic, payload)` / `subscribe(topic, listener)`) and moving
  players (`connect`, `sendTo`). Without network mode it is a harmless
  no-op (`enabled()` is false), so you never need to branch on it.
- `PlayerDirectory` (a service, `services().get(PlayerDirectory.class)`) -
  find any player who ever joined, on this server or another server of the
  network, by name or UUID. In commands, `CommandInvocation#withPlayer(index,
  player -> ...)` does that lookup for an argument and reports "unknown
  player" for you.
- Outside the game (1.2): `services().get(RemoteCommands.class)` runs any
  `/admin` command for an `Actor.remote(name, permissions)` - with the same
  checks and audit entries as in game; `StaffChat` sends into and listens
  to the staff chat. The Discord bot is built on both.
- Status for displays (1.2): `services().get(PlayerStatus.class)` (vanished,
  staff mode, frozen, muted, warnings, punishment count), `ReportOverview`
  (open reports), `MaintenanceStatus` - all answered from memory, safe on
  any thread. The PlaceholderAPI extension is built on them.
- Mute kinds (1.4): `PlayerStatus#chatMute`/`#voiceMute` and
  `Mute#kind()` (`MuteKind.CHAT`/`VOICE`/`FULL`). An extension that
  connects a voice chat registers a `dev.universaladmin.voice.VoiceChat`
  service - then the core offers chat- and voice-only mutes, and the
  extension enforces the voice part. UniversalAdmin Voice Chat is built on
  this ([voicechat.md](voicechat.md)).
- Updates (1.5): `ua.extensions().updatesFrom(this, "owner/repository",
  "myextension-")` lets UniversalAdmin's update check cover your plugin -
  staff hear about a new release, it is downloaded on its own within the
  same major version, and `/admin update` includes it. Publish your jar as a
  release asset named `myextension-<version>.jar` (tag `v<version>`), with
  a `.sha256` next to it - without one it is not installed, and neither (since
  2.6) if your `plugin.yml` names another version. A new major version waits for
  `/admin update`, unless the release has an asset named
  `auto-update-from-1.0.0.txt`: then every version from 1.0.0 on may be
  replaced by it automatically (core 2.0 and newer). If the release needs a
  newer UniversalAdmin than the one before, add an asset named
  `needs-universaladmin-2.6.0.txt`: core 2.6 and newer then installs it only
  together with, or after, that version. Only the names of these two count,
  the files can be empty.
- Forms (1.4): `GuiForm` asks for several values in one Paper dialog -
  text fields, sliders, checkboxes, option lists; see
  [gui-framework.md](../development/gui-framework.md#forms).
- Menus (1.7): your module's colour and main menu group
  (`ModuleDescriptor#color`/`#menuGroup`), a switch in "My status" and the
  status line (`ModuleContext#registerStatusToggle`), and the row of the
  player's profile your button goes in (`PlayerMenuEntry#group()`); see
  [gui-framework.md](../development/gui-framework.md#added-in-18).
- Hub pages and the audit log (1.8): `GuiRows` and `GuiButton#display` for
  rows behind coloured label panes, `GuiPage#live()` for a page that shows
  live values, `ActionDefinition.Builder#auditArgs` plus
  `audit.entry.<namespace>.<action>.title`/`.text` texts for audit entries in
  the server's language, `Migration#namespace()` to number your own
  migrations from 1, `MessageService#get(locale, ...)` for a message in one
  player's language.
- Language per player (1.9): `LocaleScope` carries the language texts are
  built in - set for your menu pages, clicks, forms and commands, handed on
  by the scheduler; `MessageService#localeOf(player)` and
  `MessageService#get(player, key, args)` for a message to one player,
  `Notification#localized(() -> ...)` for a notification built in each
  recipient's language. Work on your own threads: `LocaleScope#wrap`.
- Inventory backups (2.1): before your plugin empties or replaces what a
  player carries, `services().get(InventoryBackups.class)` stores it, so
  staff can give it back; `PlayerStatus#ownInventory` says whether what a
  player carries is theirs, or the tools of staff mode.
- What a mute stops besides the chat (2.2): `PlayerStatus#muteBlocksCommand`
  and `#muteBlocksWriting` - for a plugin that looks at commands, signs or
  books before the mute does.
- Scheduled tasks (2.4): register a `TaskKind` with
  `context.registerTaskKind(...)`, and staff can plan it like a restart or an
  announcement. You supply an id, a name, an icon, a sentence for the menu,
  the `permissions` staff needs to plan it - `start.run(...)` asks for none,
  but nobody with a staff rank can be hit by it - and `start(TaskStart)`,
  which runs your action with `start.run(...)` as UniversalAdmin itself; `form`, `read` and `check` if it has options. If it
  is announced first, `lead` says how long that takes; if the server goes
  down with it, say so with `stopsServer`. Name your form fields as you like,
  except that `task_` is taken. Never change the id or the names of the
  options: they are stored with every task. The example extension has one.
- Staff ranks (2.4): `StaffRanks` says who has which [rank](../user/team.md)
  and what it is called, for tab lists, name tags and lists of the staff. It
  answers from memory, also for players who are offline or on another server.
  Ask `Nicks#nick(uuid)` first and show no rank for a nicked player, or the
  rank gives them away - the Placeholders extension does the same.
- A line in `/admin doctor` (2.5): `context.registerHealthCheck(...)` tells
  the server owner whether what your extension needs works, see
  [below](#8-example-a-line-in-admin-doctor).
- Alerts (2.5): `ModuleContext#registerAlert` gives something you tell staff
  a switch in `/admin alerts` ([example](#9-example-an-alert-with-a-switch)).
  `notifyStaff` with a permission works as before and has no switch.
- Names of players with a nick (2.6): not everybody may read the real name, see
  [below](#10-example-the-right-name-for-every-reader).
- `UniversalAdminProvider.supports("2.1")` - ask before relying on API added
  in a later version. From 2.0 on the API has the version of UniversalAdmin.
  Do not compare the constant `API_VERSION` yourself: the compiler copies it
  into your classes, so you would see the version you compiled against. On
  UniversalAdmin 1.x `supports` does not exist yet (`NoSuchMethodError`).
- The API versions before that (`network()`, `PlayerDirectory` and
  `withPlayer` are 1.1; the status services and
  `PlayerDirectory#addIfAbsent` are 1.2; `NetworkService#vanished` is 1.3;
  mute kinds, `VoiceChat` and `GuiForm` are 1.4 - UniversalAdmin 1.5;
  `updatesFrom` is 1.5 - UniversalAdmin 1.6; `Nicks` and `PlayerNames` are
  1.6 - UniversalAdmin 1.7; the menu additions are 1.7 - UniversalAdmin 1.8;
  hub rows, live pages, audit values and migration namespaces are 1.8 -
  UniversalAdmin 1.9; the language scope is 1.9 - UniversalAdmin 1.10; from
  here on both have the same number).

## 7. Example: who may act against whom

UniversalAdmin has four [staff ranks](../user/team.md) of its own. Your
extension can add a rule to them - for ranks of another plugin, say, or "nobody
bans a player who is in an event" - with an `ActionGuard` (since 2.1),
registered in your module's `onEnable`:

```java
context.registerGuard((who, action, player) -> {
    int own = who.actor().playerId() == null
            ? 0                                             // Discord: no player, the lowest rank
            : ranks.of(who.actor().playerId());
    int theirs = player.playerId() == null ? 0 : ranks.of(player.playerId());
    return theirs > 0 && theirs >= own
            ? Optional.of(ValidationError.of(FailureReason.NOT_PERMITTED,
                    MessageKey.of("ranks.too-high"), player.displayName()))
            : Optional.empty();                             // no objection
});
```

- It is asked before every action done to a player - kicking, banning and
  unbanning, clearing or editing an inventory, gamemode, nickname, moving them
  to another server and so on, including the actions of other extensions - and
  from everywhere: menus, commands, templates, Discord. `action` says which
  one it is, if your rule is not about all of them.
- It comes on top of the permissions and can only object. The staff member
  reads your text. If a guard throws, the action does not happen.
- The console, the plugin's own housekeeping and players acting on themselves
  are not asked about. Automatic punishments (2.3) and what a scheduled task
  does (2.4) are: their actor is an `ActorType.AUTOMATIC` without a player id.
- It is often called on the main thread, and the player may be offline: keep
  what you need in memory, do not load it here.
- When your plugin is disabled, the rule is gone, and the permissions alone
  decide again.
- `ActionGuard#checkUndo` (since 2.3) is the same question about whoever issued something,
  asked before their ban, mute, freeze or warning is lifted. It has no
  objection unless you override it.
- In a menu, `GuiButton#against(action, player)` (since 2.3) greys a button out for a viewer
  who would be refused, with your text as the reason.
- Your own actions are covered if they name the player as their `target`. If
  that is not whom the action is done to, say so with
  `ActionDefinition.Builder#affects`.

## 8. Example: a line in `/admin doctor`

[`/admin doctor`](../user/doctor.md) says what is wrong with the server. If
your extension depends on something that can fail - a bot that has to log in, a
web service, a file somebody has to fill in - add a check (since 2.5) in your
module's `onEnable`:

```java
context.registerHealthCheck("bot", MessageKey.of("mybot.doctor.name"), () -> {
    if (!bot.connected()) {
        return HealthResult.fail("mybot.doctor.offline");
    }
    return bot.queued() > 100
            ? HealthResult.warn("mybot.doctor.queue", HealthResult.harmless(bot.queued()))
            : HealthResult.ok("mybot.doctor.fine");
});
```

```yaml
mybot:
  doctor:
    name: "Discord bot"
    offline: "Not connected. Check the token in config.yml, then type /admin reload."
    queue: "{0} messages are waiting. Discord is slowing the bot down."
    fine: "connected"
```

- `fail` is for what does not work, `warn` for what the owner should know. Say
  what is wrong **and** what to do about it. For `ok` a few words are enough.
  Return `null` if the check does not concern this server, for example because
  the bot is switched off. Then there is no line.
- The check runs whenever somebody opens the page, on a thread of its own, so
  it may wait for a database or a file. It has five seconds, then its thread is
  interrupted and the line says that there was no answer.
- **An embedded database that keeps its file open** (H2, for example) can be
  closed for everybody by that interruption. Do not ask it on the thread of the
  check. Hand the question to a thread of your own and wait for the answer.
- Ask Bukkit on the main thread: `scheduler.supplyOnMainThread(...).get()`.
- Only look, do not repair anything. If the check throws, that is a yellow line
  with the kind of the exception, and the details are in the server log.
- Never pass a password or a token as an argument. In the
  [report file](../user/doctor.md#the-report-file), which people post in public
  issues, only arguments that are a `MessageKey` with a text appear. Any other
  argument is left out, numbers included, because an id is a number, too. Mark a
  count or a version with `HealthResult.harmless(...)` to have it in there.
- The first argument of `ok`, `warn` and `fail` is a key from your language
  file, not a sentence. A sentence is shown on the page, but not in the report.
- When your module is disabled, the check is gone.

## 9. Example: an alert with a switch

Everybody on the staff chooses in `/admin alerts` what they are told. For an
alert of your extension to be there, describe it once and send it by its kind
instead of to a permission (since 2.5):

```java
private static final AlertKind NEW_TICKET = new AlertKind(
        Key.of("tickets", "new"),                  // stored with everybody's choice: never rename it
        TicketPermissions.VIEW,                    // who is told, and who sees the switch
        MessageKey.of("tickets.alert.new.name"),   // "New tickets"
        MessageKey.of("tickets.alert.new.description"),
        Material.PAPER);

@Override
public void onEnable(ModuleContext context) {
    context.registerAlert(NEW_TICKET);
    ...
}

// main thread
platform.notifications().notifyStaff(NEW_TICKET, Notification.localized(
        () -> messages.get(MessageKey.of("tickets.alert.new.text"), ticket.id())));
```

`platform.alerts()` answers whom that would reach (`receivers`) and whether one
player wants it (`wants`), for a text that differs per reader or a reminder
after joining. Both answer from memory. Something that must not be missed gets
no kind: send it with `notifyStaff(permission, ...)`, and it reaches everybody
who has it.

An extension that also runs on versions before 2.5 asks
`UniversalAdminProvider.supports("2.5")` first, and keeps everything that
mentions `AlertKind` in a class of its own.

## 10. Example: the right name for every reader

A player can have a [nick](../user/modules/nick.md), and staff without
`universaladmin.nick.see` must not learn who it is. Store the real name
(`PlayerNames.real(id, name)`), and ask for the name to show when somebody reads
it (since 2.6):

```java
// An answer, a line in a list, the lore of an item
String name = PlayerNames.shownTo(reader, ticket.playerId(), ticket.playerName());

// The result of an action: the name the staff member asked for
return ActionResult.success(ticket, MessageKey.of("tickets.opened"),
        context.nameFor(ticket.playerId(), ticket.playerName()));

// An alert that is not the same for everybody
platform.notifications().notifyStaff(NEW_TICKET, Notification.personal(reader ->
        messages.get(MessageKey.of("tickets.alert.new.text"),
                PlayerNames.shownTo(reader, ticket.playerId(), ticket.playerName()))));
```

- An online player from a command: `invocation.onlinePlayer(0)` or
  `Arguments.onlinePlayer(sender, name)`. Both find a player by the nick, and by
  the real name only for those who may know it. `Bukkit.getPlayer(name)` does not
  make that difference.
- An action that needs the player to be online: treat
  `context.hides(playerId)` like somebody who is not there.
- A head in a menu: `GuiItem.playerHead(viewer, player, name, lore)`. The head of
  an online player contains the name of the profile.
- A search through many records: `PlayerNames.nicksTo(reader)` has the players it
  must find by the nick and not by the name you stored.

**Is the player online?** On the profile, a `PlayerMenuEntry` gets the player as a
`PlayerRef`, by the name the page was opened with. That page can be about somebody
who is offline *for this viewer*: a vanished player, or a nicked one who was looked
up by the real name. `Bukkit.getPlayer(target.id())` finds both of them, and a button
or an icon that then shows their health, their world or "online" gives them away.
Ask `Whereabouts` instead, for the button, for `detailedIcon` and again for the click:

```java
@Override
public GuiItem icon(Player viewer, PlayerRef target) {
    return Whereabouts.here(viewer, target)
            .map(online -> GuiItem.of(Material.MAP, text("tickets.region", regionOf(online))))
            .orElseGet(() -> GuiItem.of(Material.MAP, text("tickets.region-offline")));
}
```

- `Whereabouts.here(viewer, player)`: the online player on this server, or empty if
  they are not there for `viewer`.
- `Whereabouts.elsewhere(viewer, network, player)` and `inNetwork(...)`: the same for
  the other servers of the network, and for all of them.
- `Whereabouts.seen(viewer, players)`: how many of them there are for `viewer`. A
  number that is higher than the list says that somebody is hidden.
- `PlayerNames.isBehindNick(viewer, player)`: whether the only reason is the nick.
- `requiresOnline()` is asked with the same rule: the button is not shown for
  somebody who is offline for the viewer.
- `PlayerNames.isNickTo(viewer, player)`: the page is about a nick, and the viewer may
  not know whose it is. Leave out what only one account has, such as the UUID or the
  first join: the page of the account says the same.
- While a player respawns and once they have left, `Player#getName()` is the real name
  for the server's own sake. Listeners of `PlayerRespawnEvent` and `PlayerQuitEvent`
  still read the nick; at `MONITOR` it depends on whose turn is first.

## Reference

- [docs/architecture/extensions.md](../architecture/extensions.md) - every
  extension point at a glance
- [docs/architecture/actions.md](../architecture/actions.md) - the action
  pipeline
- [docs/development/gui-framework.md](../development/gui-framework.md) - the
  GUI framework
- [docs/development/settings.md](../development/settings.md) - typed
  settings
- Javadoc: `universaladmin-api-<version>-javadoc.jar` on every GitHub release
