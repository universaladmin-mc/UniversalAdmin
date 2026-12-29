# GUI Framework

This document describes the reusable in-game GUI framework under
[`dev.universaladmin.gui`](../../src/main/java/dev/universaladmin/gui) and,
at the end, how a module builds its own page on top of it. It replaces the
"no framework decision yet" state from
[docs/architecture/gui.md](../architecture/gui.md) - that document remains
the short version of the architecture rule (a frontend only calls a
service/action), this one covers the *how*.

How a page should behave - what a button says, when it asks, which colour
means what - is in "Rules for Every Page" below.

## The One Architecture Rule Still Holds

```
GUI → application service / action → domain
```

A click handler (`GuiButton.ClickHandler`) calls a service or an `Action`,
never SQL, never multi-line computation. The framework doesn't change
that - it just gives this rule a shared, tested foundation instead of
every page bringing its own `InventoryClickListener`. See
[docs/architecture/decisions/0004-gui-service-separation.md](../architecture/decisions/0004-gui-service-separation.md).

## Building Blocks at a Glance

| Building block | Class | Purpose |
|---|---|---|
| Page | [`GuiPage`](../../api/src/main/java/dev/universaladmin/gui/GuiPage.java) | The minimal interface from ADR-0004 (`id()`, `open(Player)`). Every framework page implements it via `AbstractGuiPage`. |
| Base class | [`AbstractGuiPage`](../../api/src/main/java/dev/universaladmin/gui/AbstractGuiPage.java) | Renders the navigation bar (back/refresh/close), the rest is `renderContent(...)`. |
| List base class | [`AbstractListGuiPage<T>`](../../api/src/main/java/dev/universaladmin/gui/AbstractListGuiPage.java) | Async loading + pagination + loading/empty/error state, implemented once. |
| Session | [`GuiSession`](../../api/src/main/java/dev/universaladmin/gui/GuiSession.java) / [`GuiSessionManager`](../../api/src/main/java/dev/universaladmin/gui/GuiSessionManager.java) | Per-player state (navigation history, attributes) - see "Player Session". |
| Visible element | [`GuiItem`](../../api/src/main/java/dev/universaladmin/gui/GuiItem.java) / [`GuiButton`](../../api/src/main/java/dev/universaladmin/gui/GuiButton.java) | `GuiItem` is purely visual, `GuiButton` additionally has a click handler + optional permission. |
| Rendering | [`GuiView`](../../api/src/main/java/dev/universaladmin/gui/GuiView.java) | A rendered inventory for one player; the only place that calls `Bukkit.createInventory`. |
| Layout | [`GuiLayout`](../../api/src/main/java/dev/universaladmin/gui/GuiLayout.java) | The one slot table - see "Slots". |
| Pagination | [`Pagination<T>`](../../api/src/main/java/dev/universaladmin/gui/Pagination.java) | Pure logic (no Bukkit), used by `AbstractListGuiPage`. |
| Click routing | [`GuiListener`](../../src/main/java/dev/universaladmin/gui/GuiListener.java) | The one Bukkit listener for every GUI. |
| Icons | [`IconProvider`](../../api/src/main/java/dev/universaladmin/gui/IconProvider.java) / [`MaterialIconProvider`](../../src/main/java/dev/universaladmin/gui/MaterialIconProvider.java) | See "Icons". |
| Confirmation | [`ConfirmationDialog`](../../api/src/main/java/dev/universaladmin/gui/ConfirmationDialog.java) | Yes/no with a danger level. |
| Selection | [`SelectionDialog`](../../api/src/main/java/dev/universaladmin/gui/SelectionDialog.java) | Pick one from a list, built on `AbstractListGuiPage`. |
| Text input | [`GuiTextInput`](../../api/src/main/java/dev/universaladmin/gui/GuiTextInput.java) | Free text via the Paper dialog API - see "Search". |
| Form | [`GuiForm`](../../api/src/main/java/dev/universaladmin/gui/GuiForm.java) | Several inputs in one Paper dialog - text, sliders, checkboxes, option lists - see "Forms". |
| Bundle | [`GuiFramework`](../../api/src/main/java/dev/universaladmin/gui/GuiFramework.java) | `GuiSessionManager` + `IconProvider`, passed to every page via the constructor (`UniversalAdmin#guiFramework()`). |

## Rules for Every Page

Decided in [ADR 0037](../architecture/decisions/0037-menus-that-answer.md);
they hold for pages of modules and extensions alike.

1. **A button keeps its place.** What cannot work right now stays, grey, and
   says why; only what the viewer has no permission for is absent.

   ```java
   GuiButton bring = new GuiButton(item, SEND, click -> bring(click));
   view.place(slot, here ? bring.unavailable(text("...already-here")) : bring, viewer);
   ```
2. **Lime is on, grey is off, red is bad or dangerous** - and the name says it,
   too: `GuiSwitch.item(messages, on, label, lore)` for one switch,
   `GuiSwitch.item(messages, material, on, label, lore)` for several side by
   side, which then differ by their material and glint while on.
3. **What one needs to know is in the item's name**: "Allowed players: 3", not
   "Allowed players" with the number below. `wrapped(key, args)` turns a text
   into lore lines; whatever is still too wide is wrapped by `GuiItem`.
4. **One click with a big or silent effect asks first** and names what the
   button does. In the core through `Question.ask(viewer, framework, messages,
   settings, ConfirmationDialog.ask(title).line(...).confirmLabel(...), yes)`,
   which leaves the question out where the owner switched questions off. A form
   is a question already: say in it what will happen, name its button after the
   action, and ask nothing afterwards - except before a ban and anything that
   deletes. What can be undone exactly offers that in chat instead
   (`UndoableClick`).
5. **Every right click has a second way with a left click.**
6. **An empty page says what would be here and how it gets there**: override
   `emptyItem(viewer)` and return `nothingHere(name, hint)`.
7. **One word per thing**, in both languages: look up what the thing is called
   elsewhere before you name it. A module's name comes from `ModuleNames`, a
   setting's from `SettingTexts`, "on" and "off" from `GuiSwitch`.
8. **Each part of a page opens the page**: whoever holds the permission of one
   part finds it in the main menu - see "Main Menu" below.
9. **A page says who may see it**: override `mayOpen(viewer)` - see
   "Permissions" below.

Hints are written the same way everywhere: `gui.hint.open`, `gui.hint.change`,
`gui.hint.choose`, `gui.hint.switch-on`, `gui.hint.switch-off`; the button of a
form that stores something is `gui.save`.

## Slots

No magic numbers per feature - every page renders into the same six-row
layout, defined once in `GuiLayout`:

```
Row 0: Back (0) · Main menu (1) · page icon (4) · Refresh (7) · Close (8)
       - the rest in the module's colour (ModuleDescriptor#color)
Rows 1-4: content area, 36 slots - GuiLayout.contentSlot(0..35)
Row 5: tools (45-47 TOOL_LEFT_*, 51-53 TOOL_RIGHT_*) · Previous (48) ·
       page indicator (49) · Next (50)
```

Every slot a page leaves empty becomes a black pane without a tooltip.
Glass colours keep one meaning on every page (`GuiGlass`, see
[ADR 0027](../architecture/decisions/0027-menu-design-system.md)): black
frame and empty space, light grey divider, the module colour for "where
am I", green on/confirm, red off/danger, orange warning, white "nothing
here". `GuiItem.pane(glass)` is a plain pane, `GuiItem.glass(glass, name,
lore)` one with a text, e.g. a section label.

A page rendering its own content exclusively uses
`GuiLayout.contentSlot(index)` instead of a raw number - so "where is the
back button" stays a single, platform-wide answer.

## Navigation

The entire navigation mechanism is exactly one concept: **opening a page
is always `GuiPage#open(Player)`.**

- **Forward** (`GuiClickContext#open(GuiPage)`): remembers how the current
  page redraws itself (`() -> currentPage.open(viewer)`), pushes that onto
  `GuiSession`'s history, then opens the next page.
- **Back** (`GuiClickContext#back()`): pops the top history entry and runs
  it - which simply calls `open(...)` on the previous page again. With no
  history, `back()` closes the inventory.
- **Refresh**: the refresh button in `AbstractGuiPage` calls
  `this.open(viewer)` again on the same page - no special case, no second
  method.

No separate stack of `GuiPageId`s that would need to be kept in sync by
hand - "how do I get back here" is always executable code, never a piece
of data.

## Pagination

`Pagination<T>` is pure, Bukkit-free logic: slice calculation, clamping for
an empty/short list, `hasPrevious()`/`hasNext()`. Changing pages only
changes the page number (stored in `GuiSession` under `<pageId>.page`) and
calls `open(viewer)` again - the same refresh mechanism as above.

## Async Data

`AbstractListGuiPage<T>` is the complete reference for the required flow:

```
open() → render a loading placeholder (immediately)
       → loadItems(viewer) on the TaskScheduler
       → whenComplete(...) → scheduler.runOnMainThread(...)
       → repopulate the GuiView
```

**No inventory mutation off the main thread** - see
[docs/architecture/threading.md](../architecture/threading.md). A result
that arrives after the player has already left the page is detected
(`viewer.getOpenInventory().getTopInventory().getHolder() == view`) and
discarded, instead of mutating a closed/foreign inventory.

An error in the loaded `CompletableFuture` renders the error state
(`gui.error`, refresh retries); an empty list renders the empty state
(`gui.empty`); while loading, the loading state (`gui.loading`) - all
three via `IconProvider`/`MessageService`, never hardcoded.

## Permissions

A `GuiButton` optionally carries a `PermissionNode`. The rule is
mechanically enforced, not just documented: `GuiView#place(int, GuiButton, Player)`
only places the button if `viewer.hasPermission(...)` is true - otherwise
the slot stays empty ("hide by default").
`GuiButton#handle` checks again on click: whoever lost the permission while the
page was open is told so, and the page is drawn again without the button.

**A page has a permission as well**, because its button is not the only way to
it: other pages, a command and "back" lead there, and it may be open while the
permission is taken away. So a page answers for itself:

```java
@Override
protected boolean mayOpen(Player viewer) {
    return hasOneOf(viewer, BackupsPermissions.VIEW);
}
```

It is asked each time the page is drawn - also by refresh, "back", the paging
and once a second on a live page - and on every click. Whoever may not see it
is told so, and the menu closes. The default is `true`; a test of the core
fails for a page of its own that does not say (`PagePermissionTest`). A page
that only shows a part of itself to some viewers checks each part, too.

**GUI permission is display only.** The service/action a button ultimately
calls must re-authorize itself - see
[docs/architecture/decisions/0004-gui-service-separation.md](../architecture/decisions/0004-gui-service-separation.md)
and [SECURITY.md](../../SECURITY.md).

**What depends on the player is grey, not hidden.** Whether the viewer may do
something at all is the permission; whether they may do it to *this* player is
up to the [guards](../architecture/actions.md#guards), such as the staff ranks.
A button that does something to a player says which action and to whom:

```java
view.place(slot, new GuiButton(icon, PermissionNode.core("moderation.ban"), onClick)
        .against(ActionId.core("moderation.ban"), ActionTarget.player(id, name)), viewer);
```

If a guard would refuse that, `GuiView` draws a grey pane with the same name
and the reason instead, without a click. `undoing(action, issuer)` asks the same
about lifting what somebody else decided, and a `PlayerMenuEntry` names its
action with `action(target)`. This is display only as well: the action asks
again. A button that only opens a page is not marked, because looking is not
refused.

## Icons

No `Material` scattered through feature code. `IconProvider#resolve(GuiIcon)`
is the only place that turns a [`GuiIcon`](../../api/src/main/java/dev/universaladmin/module/GuiIcon.java)
(materialKey + label, see `ModuleDescriptor.icon()`) into a `Material`;
`MaterialIconProvider` is the default implementation (unknown key →
`PAPER` + a one-time warning, the same fallback principle as
`YamlSettingsService` for an invalid config value). The small fixed set of
framework icons (back/close/refresh/pagination/loading/empty/error/
confirm/cancel) are default methods on `IconProvider` - here too, no page
picks its own `Material`.

## Player Session

`GuiSession` (navigation history + attribute bag) and `GuiSessionManager`
(`Map<UUID, GuiSession>`) **never** hold a `Player` reference, only the
`UUID` - holding a `Player` object long-term is a classic way to
accumulate stale/dead references once the player leaves the server and a
new `Player` object is created for the same session. Every framework
class always fetches the live `Player` fresh from the triggering Bukkit
event.

A registered `AbstractGuiPage` is a singleton shared by every player (like
any other service in this codebase) - so it may hold **no** per-player
instance state itself (no `private int currentPage`!). That's exactly why
`GuiSession` exists: state that only applies to one player lives there,
keyed by its own `GuiPageId` (e.g. `core:players.list.page`), never as an
instance field of the page.

**No memory leak:** `GuiListener` removes a session as soon as the
associated inventory closes for a "real" reason (`PLAYER`, `DISCONNECT`,
...) - not on `OPEN_NEW` (that's us navigating to the next page ourselves).
`PlayerQuitEvent` additionally removes it defensively, independent of the
close-event ordering. See
[`GuiSessionManager`](../../api/src/main/java/dev/universaladmin/gui/GuiSessionManager.java)'s
class comment for the full argument.

## Click Handling

A single [`GuiListener`](../../src/main/java/dev/universaladmin/gui/GuiListener.java),
registered once in `UniversalAdminPlugin#bootstrapCore` - no feature
registers its own `InventoryClickEvent` handler. Detection is via
`inventory.getHolder() instanceof GuiView` (not the title string, which
could differ per locale).

Default behavior for every page: the entire click event is cancelled
(`setCancelled(true)`) - nothing can be taken out of, dragged into, or
shift-clicked out of the GUI. A click on a slot with a `GuiButton` fires
its `ClickHandler` with the matching `GuiClickType` (LEFT/SHIFT_LEFT/
RIGHT/SHIFT_RIGHT/MIDDLE/OTHER); a click on an empty/decorative slot is
only cancelled, nothing more.

`GuiView#editable(boolean)` turns off the automatic cancel, allowing free
drag/drop within the (synthetic, `GuiListener`-protected) `GuiView` -
used e.g. by
`dev.universaladmin.modules.players.gui.PlayerInventoryPage`/
`PlayerEnderChestPage` for the inventory/ender chest editor. A slot with a
registered `GuiButton` stays protected regardless (see `GuiListener`) - so
individual slots (e.g. decorative filler between two areas) can still be
locked on an editable page by placing them as a `GuiButton` with a no-op
handler instead of a plain `GuiItem`. The header row's glass and icon are
locked on their own.

A double click never reaches a button (the first of its clicks already did,
and it may have opened another page under the cursor), and all menus are
closed when the plugin is disabled.

`GuiView#onClose(Consumer<GuiView>)` is the attachment point for an
editable page that wants to skip a separate save button: the callback runs
once the player leaves the view - closing it or opening another page or
inventory -, by which point every drag/click by the player has already landed
in the `Inventory`.

`GuiView#onChange(Consumer<GuiView>)` is the same idea, but per click/drag
instead of only at close - for a page where "live" needs to mean instantly
mirrored onto the real target, not just "no save button." `GuiListener`
schedules it one tick after a click/drag it let through (`view.editable()`
and not a `GuiButton` slot), since Bukkit only applies the vanilla move to
the `Inventory` *after* the triggering event's handlers return, in the same
tick - by the next tick it's guaranteed visible. `PlayerInventoryPage`/
`PlayerEnderChestPage` (and the Staff Mode Inventory/Ender Chest Inspector
tools, which reuse the identical mechanism) register both: `onChange` reads
the mirror's current contents and calls
`SetPlayerInventoryContentsAction`/`SetPlayerEnderChestContentsAction`
through `ActionExecutor` silently (no chat message per item moved), and
`onClose` does the same once more as a final flush, this time with the
usual chat confirmation. "Live" here always means "no save click needed,
and the target sees it immediately", never "bypass `ActionExecutor` and
write straight into the real inventory" (see docs/user/modules/players.md
for the full reasoning on why a directly opened `PlayerInventory` of the
target is deliberately *not* the chosen path).

## Confirmations

`ConfirmationDialog` is a small inventory (not the Paper dialog API - see
"Search" below for the trade-off between the two) with a title, what will
happen, a confirm and a cancel button, and a `DangerLevel` (`NORMAL`,
`WARNING`, `DANGEROUS`) that colours its frame and the confirm button. It is
not registered in `GuiRegistry`; a click handler opens a new one each time:

```java
ConfirmationDialog.ask(text("whitelist.gui.switch.on"))
        .icon(Material.NAME_TAG)                               // of the button that was clicked
        .danger(ConfirmationDialog.DangerLevel.WARNING)
        .line(text("whitelist.gui.switch.on-effect", listed))  // as many as needed, each wraps itself
        .confirmLabel(text("whitelist.gui.switch.confirm-on")) // the action, not "confirm"
        .open(viewer, framework, messages, click -> switchOn(click.viewer()));
```

"Cancel" leads back to where the question was asked, unless `onCancel` says
otherwise. The older `ConfirmationDialog.open(...)` still works, but its button
can only say "Confirm" - name the action wherever you know it. The name is
always written in the colour of the button (green, yellow, red), whatever colour
the text has.

## Selection

`SelectionDialog.open(...)` is pick-one-from-a-list, implemented as a thin
adapter over `AbstractListGuiPage` - the same pagination/async machinery
as any other list page, just with a one-off callback instead of a
registered `GuiPageId`.

"Back" returns to the page the selection was opened from, if there was one.
Once something is selected, the history is that page's again, so the callback
can simply call `this.open(viewer)`.

## Search

Minecraft inventories have no text field, and this project rules out
packet hacks/ProtocolLib/NMS (see docs/development/architecture-rules.md).
Options considered:

- **Anvil GUI hack** (a renamable anvil as text input): only works via an
  "empty" recipe plus click interception, in practice a packet-/NMS-
  adjacent behavior depending on the implementation - rejected.
- **Chat input session** (intercept the player's next chat message):
  works, but collides with `AsyncPlayerChatEvent`/other plugins listening
  to chat, and the player types "somewhere in chat", not in a recognizable
  UI context - no clean state, no timeout without extra work.
- **Sign API**: forces a sign texture/block placement as the input
  surface - functional, but a visual and UX mismatch for a menu that's
  otherwise entirely inventory-based.
- **Paper Dialog API** (`io.papermc.paper.dialog.Dialog`,
  `Player#showDialog`, `TextDialogInput`): a server-defined,
  client-rendered input form - not a packet hack, an official part of the
  target Paper version (confirmed in this project's `paper-api` jar.
  **Chosen.**

[`GuiTextInput.request(...)`](../../api/src/main/java/dev/universaladmin/gui/GuiTextInput.java)
builds a `Dialog` with a text field plus submit/cancel button; each button
is a `DialogAction.customClick(...)` callback with `uses(1)` and a
lifetime of 30 minutes (`GuiTextInput.CALLBACK_LIFETIME`) - long enough to
write a reason, and a dialog that's never answered can't be replayed
forever.
The callback runs (like a command or a click event) on the main thread -
a caller that needs blocking IO afterward has to hop off via
`TaskScheduler` itself, same as everywhere else.

A "search" button on a future list page would call, for example:

```java
GuiTextInput.request(
        viewer, title, label, previousQuery, submitLabel, cancelLabel,
        query -> { /* filter results, reopen the page */ },
        () -> { /* do nothing, or go back to the list */ });
```

## Forms

Where a step needs more than one value, one form asks for all of them
instead of a chain of prompts ([ADR 0023](../architecture/decisions/0023-dialog-forms.md)).
[`GuiForm`](../../api/src/main/java/dev/universaladmin/gui/GuiForm.java)
builds one Paper dialog:

```java
GuiForm.builder(title)
        .message(intro)                                  // a line of text above the inputs
        .text("reason", reasonLabel, "", 255)            // single line, explicit maximum length
        .multilineText("notes", notesLabel, "", 255, 4)  // up to 4 visible lines
        .number("speed", speedLabel, -1, 1, 0.05f, 0.2f) // a slider: min, max, step, initial
        .toggle("kick", kickLabel, false)                // a checkbox
        .choice("kind", kindLabel, options, "FULL")      // cycles through GuiForm.Option(id, label)
        .open(viewer, submitLabel, cancelLabel,
                response -> apply(response.textOrNull("reason"), response.toggle("kick")),
                () -> page.open(viewer));
```

- Keys are lower-case letters, digits and `_`, unique per form.
- A form only collects: the submit callback hands the values to the same
  action as before, which validates, checks permissions and audits. A value
  that cannot be parsed reports the error and reopens the page.
- Sliders only for small, bounded ranges (health, food, XP percent,
  speeds); coordinates, border sizes and levels stay text fields.
- Text fields need an explicit maximum length - the dialog default is 32
  characters. `GuiTextInput` uses 255.
- Like `GuiTextInput`: single-use callbacks with a lifetime of 30 minutes,
  run by Paper on the main thread.
- A form has no background, its title stands on the landscape. So the colours of
  the title are lightened until they can be read there, as those of a page are
  darkened for the chest; dark green becomes a light green. `GuiTextInput` does
  the same, and neither needs a change.
- Tests hand code that handles a form a `GuiForm.Response.of(Map)`.

## Main Menu

`MainMenuPage` (`/admin` with no arguments, see below) has a row of status
tiles, three rows of modules (players, server, administration) and "My
status". A module's button is there if

1. **the module is `ENABLED`** (`ModuleRegistry#state(...)`) - one that is
   switched off in `config.yml` or failed does not show up at all, and
2. **the viewer has the permission** of its menu, or one of them
   (`ModuleDescriptor#menuPermissions`, `#opensFor`).

`MainMenuPage` only references modules through their `ModuleId`
(`ModuleId.core("players")`) and through services of the core packages
(`ReportOverview`, `MaintenanceStatus`, `PlayerDirectory`, `PlayerTools`) -
**not** through an import of a `dev.universaladmin.modules.*` class. That keeps
the GUI package independent of individual modules, see the "Package Rules"
section of the [development rules](architecture-rules.md).

A module registers its main page in `GuiRegistry` and names it in its
descriptor (`.menu(HomePage.ID, permission)`); modules of extensions appear in
the row their `MenuGroup` says. Every group keeps a row of its own, whatever is
installed: with more than eight buttons the last place is "More", a page with
the rest (`MoreButtonsPage`). The same goes for the extensions in the settings.

**A page whose parts have permissions of their own** is declared with
`.menuForAnyOf(HomePage.ID, first, others...)`: whoever holds one of them gets
the button. The page then leaves out everything the viewer may not use - a
`GuiButton` with a permission does that by itself, what only shows something
has to ask. `ModuleMenuTest` reads every main page and fails if a part has a
permission that does not open the page.

## The `/admin` Command

- `/admin` (no argument): opens `MainMenuPage` for a player (permission
  `universaladmin.menu.open`, otherwise `error.no-permission`). For
  console/command blocks (can't see an inventory), the previous text
  status report remains.
- `/admin reload`: unchanged, entirely separate from the menu - see
  [docs/user/configuration.md#reload](../user/configuration.md#reload).

## Extensions

Everything in the table above except `GuiListener` is part of the API and
stays source and binary compatible (see
[docs/architecture/extensions.md](../architecture/extensions.md)): an extension
builds its pages with the same classes as a built-in module and gets the frame,
the wrapped tooltips and the readable titles without doing anything for them.

## A Module Builds a Page: Example

A list of players, reduced to what matters. The service comes from the module
(see [docs/development/adding-module.md](adding-module.md)):

```java
package dev.universaladmin.modules.players.gui;

public final class PlayerListPage extends AbstractListGuiPage<PlayerProfile> {

    public static final GuiPageId ID = GuiPageId.core("players.home");

    private final PlayerService playerService;

    public PlayerListPage(
            GuiFramework framework, MessageService messages, TaskScheduler scheduler, PlayerService playerService) {
        super(ID, framework, messages, scheduler);
        this.playerService = playerService;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, PlayerPermissions.VIEW); // however they got here
    }

    @Override
    protected Component title(Player viewer) {
        return text("players.gui.title"); // a new lang key, no hardcoded string
    }

    @Override
    protected CompletableFuture<List<PlayerProfile>> loadItems(Player viewer) {
        return playerService.allProfiles(); // service, no repository/SQL knowledge here
    }

    @Override
    protected GuiItem render(PlayerProfile profile) {
        return GuiItem.of(Material.PLAYER_HEAD, Component.text(profile.lastKnownName()));
    }

    @Override
    protected void onSelect(GuiClickContext ctx, PlayerProfile profile) {
        ctx.open(new PlayerDetailPage(framework, messages, profile)); // forward navigation
    }
}
```

Registration in the module's `onEnable`:

```java
context.platform().guiPages().register(
        new PlayerListPage(context.platform().guiFramework(), context.platform().messages(),
                context.platform().scheduler(), playerService));
```

No `InventoryClickListener`, no pagination code, no manual main-thread
hopping - `AbstractListGuiPage` provides all of that. The click handler
(`onSelect`) only calls navigation and (indirectly, through the service)
domain logic, never SQL or computation directly - see "The One
Architecture Rule Still Holds" above.

## Added in 2.5

See "Rules for Every Page" and
[ADR 0037](../architecture/decisions/0037-menus-that-answer.md).

- **`GuiSwitch`**, **`GuiButton#unavailable(reason)`** and
  `GuiItem#unavailable`, `#glint`, `#amount`.
- **`GuiLore`**: `wrap(text)` breaks a text into lore lines, `fit(lore)` does it
  for lines that are too wide - `GuiItem` calls it for every item. A page has
  `wrapped(key, args)`.
- **An entry that throws costs itself, not the page**: `PlayerMenuRegistry`
  hands out guarded entries (`GuardedPlayerMenuEntry`), and the main menu asks
  modules and switches through `Contributed`. One that fails is left out or
  grey, with one warning per entry and cause in the log. Whatever else the core
  draws for somebody else should go through `Contributed`, too.
- **Icons have our text only**: `GuiItem.of` and `#playerHead` hide what the
  game writes into a tooltip on its own, such as the attack damage of a sword.
  To show a real item with everything it says, use `new GuiItem(itemStack)`.
- **`AbstractListGuiPage#emptyItem(viewer)`** and `nothingHere(name, hint)`.
- **A page without anything for the viewer says so**, if it left out buttons for
  lack of a permission. Leave the permission to the `GuiButton` instead of
  asking for it before, and it works by itself.
- **`GuiClickContext#canGoBack()`**: whether `back()` leads to a page - it does
  not on a page that was opened by a command.
- **`GuiItem#playerHead(viewer, player, name, lore)`** (2.6) takes a `PlayerRef`:
  the head that belongs to the name `viewer` reads, so the real skin for a record
  that is called by the real name. The one without a viewer (2.5) is deprecated.
- **`PlayerNames`**: `shownTo(viewer, player)`, `isBehindNick(viewer, player)` and
  `inRecordOf(viewer, asked, recorded)` - what a menu may call a player, see
  [ADR 0025](../architecture/decisions/0025-nick-system.md). **`Whereabouts`** (2.6)
  - whether that player is online for `viewer`, and where.
- **`AbstractGuiPage#mayOpen(viewer)`** and `hasOneOf(viewer, permissions...)` -
  see "Permissions". A page of an extension from before 2.5 stays open to
  whoever gets to it, as it was.
- **`ConfirmationDialog.ask(title)`** - see "Confirmations".
- **`GuiStyle#windowTitle(title)`**: the colours of a title are darkened until
  they can be read on the grey of a chest. A page needs no change; override it
  in a style of your own.
- **`GuiLayout.CENTER_SLOT`**, the middle of the content area.
- **`ModuleDescriptor.Builder#menuForAnyOf(page, permissions...)`**,
  `ModuleDescriptor#menuPermissions` and `#opensFor(viewer)` - see "Main Menu".
- **`GuiRows.label(view, slot, glass, label)`**: the label of a row whose buttons
  have slots of their own. Place the buttons first; without one to its right
  there is no label.
- **`GuiButton#withItem(item)`**: the same button with another icon, for a name
  that gets a number once it is loaded.
- **`PlayerMenuEntry#detailedIcon(viewer, target)`**: looks up what a profile
  button should also say - "Notes (2)". The profile is drawn without waiting
  for it.
- **`cancelLabel`** of a confirmation: where "Cancel" is not what the other
  button does ("Not yet").

## Added in 2.2

- **`GuiActions.ifStillThere(viewer, afterwards)`**: runs `afterwards` only if
  the viewer is still where they are now. For everything that opens a page
  after something that takes a moment; `runAndReport` does it already.

## Added in 1.10

- **Pages speak their viewer's language** ([ADR 0029](../architecture/decisions/0029-language-per-player.md)):
  `open(viewer)` draws in `LocaleScope` of the viewer, clicks and form
  answers run in the clicker's, and the scheduler hands the scope on - so
  `text(...)` needs no change. A message to another player: build it with
  `MessageService#get(player, key, args)` or inside
  `LocaleScope.run(messages.localeOf(player), ...)`.

## Added in 1.9

- **`GuiRows`** (API 1.8): `GuiRows.place(view, viewer, row, column, glass, label, buttons)`
  draws a label pane and the buttons after it and returns those that did
  not fit; `GuiButton.display(item)` puts a value among buttons. See the
  colour meanings in [ADR 0027](../architecture/decisions/0027-menu-design-system.md).
- **Live pages** (API 1.8): a page whose `live()` returns true is drawn
  again once a second while it is open. It must draw synchronously - a
  page that loads asynchronously would flash its loading placeholder.
- **`GameNames`** (core): game modes, difficulties, effects and entity
  types as translatable components, `GameNames.arg(...)` for a message
  argument (`<lang:...>`), `GameNames.clock(ticks)` for the time of day.

## Added in 1.8

- **The frame** (see "Slots"): `AbstractGuiPage` draws the header in the
  module's colour and the main menu button; override `accent()` or
  `header(viewer)` for a page of its own colour or icon.
- **The window stays open** between pages of the same size: `open` redraws
  into the `GuiWindow` the viewer has open and changes its title. A late
  async render checks `GuiView#isOpenFor(viewer)`, which is only true for
  the view that is current in that window.
- **`ModuleDescriptor#menuGroup`/`#color`** (API 1.7): the main menu
  groups modules (`MenuGroup`) and colours each page's header.
- **`StatusToggle`** (`ModuleContext#registerStatusToggle`, API 1.7): a
  switch in the main menu's "My status" row and, while on, in the status
  line in the action bar. `ActionStatusToggle` runs an action per click.
  If a click does something else than switching, e.g. asks for a value
  first, override `StatusToggle#hint` (API 2.3).
  Before sending your own action bar, call
  `StatusToggleRegistry#pauseStatusLine` so it stays readable.
- **`PlayerMenuEntry#group()`** (API 1.7): the row of the player's profile
  a button goes in - `MODERATE`, `VIEW`, `HELP` or `MORE` (the default).
- **`GuiClickContext#page()`** (API 1.7): the page a click happened on, to
  come back to it after a dialog.
- **`ConfirmationDialog`** has a frame in its danger level's colour and
  clickable panes either side of "confirm" and "cancel".

## Added in 1.5

- **`GuiForm`** (API 1.4) - see "Forms". The punish wizard, adding to the
  whitelist, title broadcasts, enabling maintenance, the world border and
  the player values use it.

## Added in 1.0

- **Main menu** entries come from `ModuleDescriptor#menu(homePage,
  permission)` and `#menuOrder` - the menu lists every enabled module with a
  registered home page; names come from `menu.<namespace>.<module>.*` keys
  when present.
- **Profile buttons** from any module or extension: `PlayerMenuEntry` +
  `PlayerMenuRegistry` (`ModuleContext#registerPlayerMenuEntry`).
- **`AbstractListGuiPage#renderControls`** places filter/add buttons in the
  free top-row or bottom-row slots.
- **`GuiActions.run(...)`** executes an action from a click and reports a
  failure to the viewer.
- **`ConfirmationDialog`** returns to the page it was opened from and is
  single-use; every button ignores a second click within 150 ms.

