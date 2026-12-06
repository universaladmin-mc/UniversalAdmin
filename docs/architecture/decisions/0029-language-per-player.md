# 0029 - Each Player in the Language of Their Game

## Status

Accepted (1.10.0). Builds on [ADR 0012](0012-safe-messages.md) and
[ADR 0026](0026-language-files-hold-only-overrides.md).

## Context

Every text came from one language, `general.language`. On a server with
staff from several countries someone always read UniversalAdmin in a
language that is not theirs, and switching it switched it for everybody.
Minecraft tells the server the language each player's game runs in
(`Player#locale()`).

Texts are built in hundreds of places - menu pages, commands, actions,
listeners - through `MessageService#get(key, args)`, often on another thread
than the one the request started on (a database query, then the answer).
Passing a language into every one of those calls would touch all of them,
and every extension.

## Decision

- **A language scope per thread** (`LocaleScope`, API 1.9): while
  UniversalAdmin works for one player, the thread carries that player's
  language, and `MessageService#get` looks texts up in it - then in the
  server's language, then in en_US. Code that builds texts does not change.
- **The frameworks set it:** a menu page is drawn in its viewer's language,
  a click and a form answer are handled in the clicker's, a command in its
  sender's - every reply of a `CommandInvocation` in any case.
- **The scheduler hands it on:** `TaskScheduler#supplyAsync`/`#runAsync` run
  their work - including what completes the future and reacts to it - in the
  scope they were handed in from, and `#runOnMainThread` runs its task in the
  scope it was submitted in. An answer that arrives after a database query is
  still in the player's language.
- **A message for someone else** is built in the recipient's language:
  punishment notices for the target, staff notifications
  (`Notification#localized`, built again for each recipient), staff chat,
  fake join/leave messages, the frozen player's title. `MessageService#get(player, key, args)`
  is the shortcut for one recipient.
- **Which language:** `MessageService#localeOf(player)` - the game's
  language if UniversalAdmin has texts in it (bundled or the server owner's
  `lang/<locale>.yml`): the exact one, otherwise one of the same language
  (de_AT gets de_DE). Anything else gets `general.language`.
  `general.per-player-language: false` gives everyone `general.language`, as
  before.
- **What stays in the server's language:** things meant for everyone at once
  that are built once - the frozen player's marker (one entity all staff
  see), texts the server owner typed (maintenance and broadcast messages),
  the console.

## Consequences

- A staff member reads menus, replies and notifications in their own
  language without anyone changing a setting, and the server owner's
  `lang/<locale>.yml` overrides apply per language as before.
- Work started outside the frameworks - a timer, a listener for an event -
  has no scope: it speaks the server's language unless it sets one with
  `LocaleScope#run`. Extensions get the scope in their menu pages and
  commands for free.
- The scope is a thread-local: code that hands work to its own threads or
  executors, not UniversalAdmin's scheduler, must pass it on itself
  (`LocaleScope#wrap`).
