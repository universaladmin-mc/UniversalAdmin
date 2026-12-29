# 0037 - Menus That Answer: Rules for Every Page

## Status

Accepted (2.5.0). Builds on [ADR 0023](0023-dialog-forms.md) (forms) and
[ADR 0027](0027-menu-design-system.md) (one look for every menu); replaces
the meaning of red in the latter.

## Context

Two reviews went through every page of the menu, one as somebody who has just
set up a server, one as a head moderator. The frame, the rows and the forms
held up. What did not were the same few things on many pages:

- **A click did something nobody expected.** "Spawn: 0 -60 0" on a world's
  page looked like information and moved the world spawn. Another database
  was saved with one click. A game rule flipped without a word.
- **The menu did not say why something was not there.** A button was missing
  because a player was offline, because a filter was empty or because nothing
  was counting down - and the ones beside it moved into its place, so that a
  hurried second click hit something else.
- **Colours said the opposite of each other.** Red meant "off" on one page,
  "dangerous" on the next, and "maintenance is on" on a third. Whoever cannot
  tell red from green saw nothing at all.
- **The important part was in the tooltip**, or in a line 119 characters wide
  that ended beyond the edge of the screen. Gold titles on the light grey of
  a chest had a contrast of 1.1 : 1.
- **Some things only worked with a right click**, which a player on a phone or
  a console does not have.
- **An empty page said "nothing here"**, not what would be there.
- **One thing had several names** - restart, shutdown, lifecycle; allow-list,
  allowed players; staff chat, team chat - and the German menu had raw keys
  and English words in it.

## Decision

Nine rules hold for every page, built in or of an extension:

1. **A button keeps its place.** If it cannot work right now it stays, grey,
   and says why (`GuiButton#unavailable`). Without the permission it is
   absent, as before - somebody who may not do a thing need not know of it.
2. **Lime is on, grey is off, red is bad or dangerous.** Never by colour
   alone: the name says "on" or "off", and the item is another one or glints
   (`GuiSwitch`).
3. **What one needs to know is in the item's name** - the number, the state,
   the value. The lines below explain it. No line is wider than 50
   characters; longer ones wrap.
4. **One click with a big or a silent effect asks first**, says what happens
   and names the action on the button. Big is what many notice or what cannot
   be taken back; silent is what nobody notices, not even the one who
   clicked. A form is a question already: nothing is asked after it, except
   for a ban, an IP ban and anything that deletes. Where it can be taken back
   exactly, an "undo" in chat replaces the question (`UndoableClick`).
5. **Every right click has a second way with a left click.** It may be a
   shortcut, never the only way.
6. **An empty page says what would be here**, and how it gets there. A page
   whose buttons all need a permission the viewer lacks says that: `GuiView`
   notices it, no page has to.
7. **One word per thing**, in the menu, in chat, in the audit log and in the
   documentation. German without English leftovers; ban, kick and mute are
   German words by now.
8. **Each part of a page opens the page.** If the parts of a module's main page
   have permissions of their own, whoever holds one of them gets the button in
   the main menu (`ModuleDescriptor.Builder#menuForAnyOf`), and the page shows
   them that part and nothing else. A part that acts on something in a list -
   a world, a player, the entities - needs the permission to see the list.
9. **A page knows who may see it** (`AbstractGuiPage#mayOpen`) and does not
   rely on the button that leads there: the same page is reached from several
   places, by a command, through "back" - and it stays open while a permission
   is taken away. It is asked each time it is drawn and on every click. If a
   page shows more to one viewer than to another, it draws less, not a filter
   the viewer can take off.
10. **A click does what its button said, or nothing.** Two people have the same
   page open, and one of them changes something: the other one's "off" must not
   switch it on again. The page keeps what it showed and compares before it
   acts (`Meanwhile`); the viewer reads what it is now. A form writes only what
   was changed in it. "Undo" takes back the viewer's own change and leaves
   alone what somebody chose since.
11. **A tooltip has an end.** What can be long is cut off and counted: "and 45
   more" (`AndMore`). The same goes for a row of buttons (`MoreButtonsPage`).

What ADR 0027 decided stays: the frame, the rows behind glass panes, staff
status in the action bar. There is still no sidebar and no boss bar.

**What can be done once is done in one place**, so that pages of extensions
get it without a change:

- `GuiItem` wraps every lore line (`GuiLore#fit`), and a page's window title is
  darkened until it can be read on the chest (`GuiStyle#windowTitle`, at least
  5 : 1). The title of a form stands on the landscape and is lightened instead
  (`WindowTitle`). The item in the header keeps the colours the page gave it.
- `GuiItem.of` and `#playerHead` make icons, and an icon has our text only: what
  the game writes into a tooltip on its own ("6 Attack Damage" on a sword,
  "Original" on a written book, "Dynamic" on a player's head) is hidden, with
  every item flag there is and with the tooltip component for the parts
  that have no flag. A real item - in an inventory, a backup - goes through the
  constructor of `GuiItem` and keeps its lines. Nothing helps with smithing
  templates and the disc fragment, so they are no icons. The menu scenarios ask
  the server for the finished tooltips, on every version they run on.
- `AbstractListGuiPage#emptyItem` and `AbstractGuiPage#nothingHere` draw the
  empty page.
- `ConfirmationDialog.ask(title)` builds a question with an icon, wrapped lines
  and a named button, its name in the colour of the button. In the core,
  `Question` asks it only where the owner has not switched questions off
  (`gui.confirmations`).

**What the menu cannot offer it does not show.** `maintenance.enabled` only
counts for a fresh installation and is no longer in the settings menu;
`modules.settings` can only be switched off in `config.yml`, because the way
back would be gone with it.

### The pages about people

Profile, punishing, punishment lists and reports are the pages used in a hurry.
What the rules mean there:

- **Fixed slots.** The profile, the page of a report and the page for punishing
  give each button a slot (`ReportPlaces` in the reports module). Buttons of
  extensions go into the slots left in the row of their group, in the order
  they were registered; what does not fit is behind "More". A row whose
  buttons have places of their own gets its label from `GuiRows#label`, and
  only if something is in it.
- **Every button says in one line below its name what it does**, as long as it
  works; one that does not says why instead.
- **The page never waits for a number.** "Notes (2)" is drawn as "Notes" and gets
  its number when the database has answered
  (`PlayerMenuEntry#detailedIcon`, `GuiButton#withItem`) - in place, so nothing
  moves.
- **One form for one punishment.** Kind first, then reason and duration in one
  form. Nothing is preselected: a reason and a duration somebody did not
  choose are how the wrong punishment is handed out. What does not work comes
  back in the same form, with everything that was typed. Only bans and IP bans
  ask afterwards, and the button says for how long; the question before an IP
  ban names who else plays from that address.
- **An IP address is behind a click** of its own, which is in the audit log. It
  used to be on the profile, for everybody who looked over a shoulder.
- **One list of punishments** with a filter instead of one page per question. A
  button is a start filter, so "Banned (3)" and "Punishment history" are the
  same page. Every page is a query of its own, counted by the database: there
  is no limit after which old punishments are out of reach.
- **A warning is not "in force".** It counts, but it holds nobody back; between
  every warning ever, the two bans that mattered were not found.
- **A report about oneself** can be read, but somebody else has to take, resolve
  or reject it. Operators and holders of `uarank.owner` are excepted: a server
  may have nobody else. This is the one thing staff could do before 2.5 and
  cannot do any more.
- **After closing a report the next one opens** that nobody else is handling.
  Reports are worked through, and the way back to the list was the most
  frequent click of all.

## Consequences

- Muscle memory works: the same action is in the same slot whether it is
  possible at the moment or not. The price is a grey button here and there.
- `gui.confirmations: false` switches off every question asked with one click.
  Questions that delete something for good are asked all the same.
- Tests keep the rules that can be tested: no text of the language files is
  wider than a tooltip, every setting has a name and a topic in both
  languages, every titled colour is readable, every action has a sentence in
  the audit log.
- API 2.5 adds `GuiLore`, `GuiSwitch`, `GuiItem#unavailable`, `#glint` and
  `#amount`, `GuiButton#unavailable`, `GuiLayout#CENTER_SLOT`,
  `AbstractListGuiPage#emptyItem`, `AbstractGuiPage#nothingHere` and
  `#wrapped`, `GuiStyle#windowTitle`, `ConfirmationDialog.ask`,
  `GuiButton#withItem`, `GuiRows#label` and `PlayerMenuEntry#detailedIcon`. Everything
  has a default; extensions built against older versions keep working, and
  their long lore lines and gold titles are readable, too.
- `PunishmentListPage` pages by offset, not from the last entry seen: staff want
  "page 2 of 7", and one punishment more or less while turning a page costs
  nothing. It orders by time before number, because punishments imported from
  another plugin are older than their numbers.
- Rejected: hiding what cannot work and moving the rest together (saves space,
  but nobody learns where things are); a second question after every form
  (people stop reading questions); red for "off" (half of a normal page would
  be an alarm).
