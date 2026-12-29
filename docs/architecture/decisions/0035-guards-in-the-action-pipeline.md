# 0035 - Who May Act Against Whom Is Asked in the Action Pipeline

## Status

Accepted (2.1.0). Replaces the "policy hook" of the moderation module.

## Context

A permission says what somebody may do, not to whom: every helper who may
kick can kick the owner. The moderation module had a `ModerationPolicy` for
this, documented as open to extensions. It was not: the interface was not in
the API, and the module read it once in its `onEnable`, before any extension
starts. It also covered six kinds of punishment only. Clearing an inventory,
setting a gamemode, changing a nickname or lifting a ban never asked it, and
every new action would have had to remember to.

## Decision

- **An `ActionGuard`** is asked by `ActionExecutor`, after the permission and
  before the validation, about every action that is done to a player - so for
  menus, commands, templates and Discord alike. Modules and extensions
  register one with `ModuleContext#registerGuard`; it is gone when they are
  disabled. Guards are read at each action, so it does not matter who starts
  first.
- **It can only object.** What the permissions forbid stays forbidden. There
  can be several, and one objection is enough - unlike a service, of which
  there can only be one.
- **Guarded is the default.** The player is the action's target; only an
  action whose target is somebody it is not done to says so
  (`ActionDefinition.Builder#affects`, `#affectsNobody`). A test enables the
  built-in modules and compares the actions without a guard with a list, so
  that a new one cannot be forgotten.
- **Not asked: the console, the plugin's own housekeeping, and players acting
  on themselves.** Otherwise a rule could lock everybody out, stop a scheduled
  unban, or keep people of the same rank from healing themselves. Discord is
  asked, and since 2.3 rules that punish by themselves
  (`ActorType.AUTOMATIC`): nobody decided to act there, which is no reason to
  protect less. Their actors have no player id, just like the console - telling them
  apart is why the guard gets the whole context.
- **A guard that throws is an objection.** The action does not happen and the
  log names the guard.
- **What is not an action asks by itself**, with `ActionExecutor#objection`:
  the live inventory and ender chest editors (which then stay view-only), and
  removing a note, where the player is only known after the note was read, and
  an IP ban about everybody else at the address.
- **Whose decision is undone is a second question** (`checkUndo`,
  `ActionExecutor#undoObjection`), asked about the issuer before a punishment is
  lifted. It has no objection by default, so a guard only about targets stays a
  lambda.
- **Menus ask beforehand** (`GuiButton#against`, `#undoing`) and show a grey
  button with the reason. That is why a guard must be cheap and must not have
  side effects.

UniversalAdmin's own guard are the [staff ranks](0036-staff-ranks.md).

## Consequences

- `ModerationPolicy` and the text `moderation.action.policy-denied` are gone.
  The guard brings its own text, which can say why.
- A guard answers synchronously, often on the main thread. Ranks of offline
  players have to be in memory.
- `ActionDefinition` has one more component; the old constructor stays.
- An IP ban knows who is online on this server, and with alt detection the
  accounts that used the address lately. Without it, nobody is asked about an
  offline player who shares the address.
- Actions against nobody in particular (maintenance mode, clearing the chat)
  are not asked about, although they reach everybody.

## Alternatives

- **The policy in the API, looked up at every punishment.** The smaller
  change, but still a hook six actions know about.
- **A new kind of `ActionValidator`.** It belongs to one action and is set by
  whoever registers it, not by somebody else for all of them.
- **An asynchronous guard**, which could read the target's rank from the
  database. Every action would wait for it, and the menus could not show
  beforehand what will be refused.
