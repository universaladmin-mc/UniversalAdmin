# 0031 - Chat Protection

## Status

Accepted (2.2.0). Builds on [ADR 0018](0018-punishment-templates.md),
[ADR 0023](0023-dialog-forms.md) and [ADR 0025](0025-nick-system.md).

## Context

Keeping a chat clean by hand means that somebody has to read it. Server
owners install a filter plugin for that next to UniversalAdmin, and then
have two places for mutes, two sets of permissions and two plugins that
cancel the same event. Such filters have a bad name for two reasons: they
hit ordinary sentences, and they are configured with regular expressions,
of which one bad one can stop the chat of the whole server.

## Decision

**Part of the Chat module, not a module of its own.** It shares the order
with chat lock, slow mode and staff chat, and nobody wants one without being
able to find the other. It lives in `modules.chat.protection`, has its own
settings (`chat.protection.*`), permissions and database numbering
(namespace `core:chat`), and one main switch.

**Three parts that know nothing of each other's side:**

- `detect` finds things in a text: addresses, words, repeated letters,
  capitals. No Bukkit, no settings, no state.
- `ChatProtection` runs the rules in order over one message and returns a
  verdict: the text to send, what was found, blocked or not. It keeps what
  players sent in the last minutes, in memory.
- `ProtectionListener` turns events into messages and verdicts into events;
  `ViolationService` stores, tells staff and punishes.

**Detectors are code, not configurable patterns.** Every one runs over a
*folded* text once - lower case, accents and look-alike characters replaced,
with a map back to the original positions - and takes linear time. The owner
sets limits and lists, not expressions. What makes them careful:

- An address needs a known ending. A name that is written apart from its
  ending ("example . com") needs a stronger sign than one that is not. Half
  of the short endings are words in some language ("ok.si vamos", "das tat
  weh.au"), others are what people call a country ("where are you
  from.uk?"). A bare name with one of them only counts if the message is
  nothing else, if the name says that it is a server ("examplecraft.eu"), or
  if "join", "ip", "server" and the like stand right next to it - and never
  after an ordinary word ("spawn.shop", "ok.de"). `.de` and `.net` always
  count, except before the words that make them "de nada" or "net so gut". A
  path or a port alone proves nothing either ("nice.gg/wp", "base.at: 1200
  64 300"). Decimal numbers and versions never are addresses, and four
  numbers ("koords 100.64.200.70") only with a port, such a word next to
  them, or if they are the whole message. In doubt the message is sent: an advert that
  slips through costs less than a player who may not say an ordinary
  sentence.
- A blocked word is a whole word unless the entry says otherwise with `*`,
  and `!word` makes exceptions. Disguises are undone, but letters that were
  spaced apart only match if the whole run of single letters is the word.
- Names of online players are never held against a message.

**What they do to ordinary chat is written down.** `src/test/resources/chat`
has several hundred messages as people type them, with what happens to each,
and the adverts that get through. A test compares both with the detectors, so
nobody makes a rule stricter without seeing whom it hits.

**Checking has a budget.** Signs, books and commands are checked on the main
thread, and a book has a hundred pages. Everything somebody writes at once
shares one `Effort`, counted in characters looked at: about 20 ms, several
times what a full book needs. That count is the same on every machine, but it
does not know what looking at a character costs - a class with 300 characters
in an owner's expression is 300 comparisons. So there is a second limit, 50 ms
on the clock, looked at every 2,000 characters, also inside a word and inside
an expression. What is over either goes through without being compared with
the word list - a text made to be expensive must not be worse than one that
is not checked. Within it, each different word is looked up
once, and entries with `*` are found with one pass over the word (a trie with
fallbacks, as in Aho-Corasick), whether there are ten or two thousand.

**Regular expressions are possible, but guarded.** `regex:` entries run on a
text that counts how often it is read; a match that needs too many steps is
stopped. Java's regex engine has no other way to limit it, and running it on
another thread with a timeout would leave that thread burning. The limit
grows with the square of the length, because the usual slow expression reads
the text again from every position, and stopping skips only that message:
otherwise one long, harmless message would switch off a rule for everybody.
Only an expression that fails several times with texts of up to 32
characters (by the count, not by the clock: a server that stood still for a
moment is not its fault) - which takes an exploding one - is switched off until the next
reload, and staff are told at once. A `.*` at the beginning or end is left
out: a match may be anywhere, so it changes nothing but the time.

**The check runs at LOW**, after the Chat module's own listener (registered
first): staff chat, lock and slow mode have cancelled their messages by then.
Chat plugins that format or forward at NORMAL and later get the changed text.
A message of a muted player is left to the mute check at HIGH, which may
have to ask the database; the check itself only knows memory. The same goes
for commands, signs and books the mute stops: nobody receives them, so they
are no violation. `PlayerStatus` answers that, as it does for the chat.

**Only the content is changed**, component by component, so that colours and
click events of a message survive. An unchanged message keeps its signature.
A changed one still carries the signed original: the client shows it behind
the "modified" marker, and *instead of* the new text to players who only want
secure chat. For lower case that does not matter. For stars it would make the
filter pointless, so those messages are delivered as system messages - at
MONITOR, rendered by whichever renderer the event has by then, to whichever
players other plugins left among the viewers. The rest of the event (console,
plugins that read it) is untouched.

**Only messages that were sent count** for repetitions and flooding. If
blocked ones counted, a player who keeps trying would never get out again.
Private messages are compared per recipient - wishing five friends a happy
new year is no spam - and other numbers make another message: "at 100 64 200"
and "at 150 64 200". Counting is per server and in memory.

Two things people do that look like spam are not: one word of thanks or
greeting may be repeated three times as often as anything else - somebody
welcomes everybody who joins - and the numbers of a countdown are one
message, if they come at the pace of counting. Both are recognised by what is
written (`ChatWords`, `MessageHistory#countsDown`), not by settings: nobody
would look for them.

**Only what the player added counts** on signs, in books and in the names of
items (`TextBefore`). Finds are compared with those in the text as it was,
and crossed off one by one. Comparing lines instead would blame whoever adds
a word to a line with an invite, and would miss an address made of an old and
a new line. A private message to somebody who watches over the chat is not
checked for its content: a protection that punishes the player who reports an
advert works for the advertiser. It is limited to staff the writer can see
under their real name, since "it was sent" is an answer, too.

**Violations are stored** in `ua_chat_violations`, at most one per second,
player and rule, with the text and with the name others saw, for staff who
may not know who is behind a nick; they are deleted after
`chat.protection.keep-violations`. They are not in the audit log: that is
about what staff did, and a busy chat would fill it. Changes to the rules and
the word list are audited, and so is every automatic punishment.

**Automatic punishments use templates only**, through a small service
interface the Moderation module provides (`TemplatePunisher`). Steps, reasons,
notices and network-wide enforcement exist there already. Off by default.

The issuer is called "Chat protection" and is an `ActorType.AUTOMATIC`, not
the system: it may do everything, but the
[action guards](0035-guards-in-the-action-pipeline.md) are asked as for a
person without a rank. Whoever they protect - a staff rank, an extension's
rule - is not punished, and staff hear once per limit that they would have
been. Without such a guard nobody is protected, only exempt with
`chat.protection.bypass`.

**One message is one offence.** Capitals, repeated letters and an advert in
one message count for three rules, but only the first in their order that has
reached its limit punishes; the others do so with the next message. The same
text at the same place within five seconds is counted, listed and told once -
three clicks on one item in an anvil are not three adverts.

**The word list is a text file**, `blocked-words.txt`. Lists are long, are
copied from elsewhere and have comments; YAML and `config.yml` are made for
neither. Changing an entry in game rewrites only its line. It is empty from
the start: which words are too much differs from server to server, and a list
in the jar would be wrong for most of them. In a network every server has its
own.

**On for a new server, off after an update.** The rules are careful, the
default reactions mild, nobody is punished on their own, and a protection
that has to be found first protects nobody - so a new server starts with it.
But updates install themselves, and no update may change overnight what the
players of a running server can write. There it waits: the console names it
once, the Chat menu shows it as off with what it would do, and one click or
`/admin filter on` switches it on.

This is a general rule of `ConfigCompletion`, not one of the Chat module: its
list `UPDATE_VALUES` names options that an existing `config.yml` gets with
another value than a new one, and what the console says then. The value is
set in memory before the file is written, so it also holds for a file that
is read-only or broken - and instead of the default for a value nobody can
read (`enabled: aus`). "Reset to default" writes the default into the file
instead of removing the line, or the next start would take the option for a
new one. Later options that affect players belong on the same list.

## Consequences

- A server needs no second plugin for the chat; staff see violations next to
  reports and punishments.
- Updating to 2.2.0 changes nothing for players. The price is that owners who
  read neither console, menu nor changelog never learn that it exists.
- Two servers with the same version can differ in `chat.protection.enabled`
  without anybody having changed it; `/admin filter` says which it is.
- A starred message cannot be reported to Mojang by other players - it was
  never sent to them.
- Plugins that read the old `AsyncPlayerChatEvent` run before Paper's event
  and see the message as typed. Nothing that listens to Paper's event can
  change that.
- Violations and the notices in the log contain what players wrote, including
  private messages. The setting says so and can switch both off - also what a
  network passes on, which its shared table keeps for some minutes. Not even
  a hash of the text goes there: nothing needs it, and for a short message it
  gives the text away.
- New endings have to be added to the list by an update. An unknown one is
  only found with `www.` or `http://` in front.

## Alternatives

- **A list of patterns in config.yml**, as most filters have. Powerful, but
  every owner ends up with the same copied expressions and their mistakes,
  and nothing explains why a message was blocked.
- **Cancelling the event and sending every changed message ourselves.**
  Would break plugins that rely on the event, and lose the signature of
  messages that only needed lower case.
- **A shared word list for a network.** Better for some networks, but the
  file is what makes the list easy to maintain; a shared list would have to
  live in the database. Can be added later without changing the format.
- **An online service that rates messages.** Would send the chat of
  Minecraft players - many of them children - to somebody else.
