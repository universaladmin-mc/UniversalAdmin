# Chat

Chat moderation tools that work next to any chat-formatting plugin -
UniversalAdmin reroutes or blocks messages or corrects their text, it never
reformats public chat. The [chat protection](#chat-protection) keeps the chat
clean on its own.

## Staff chat

- `/staffchat <message>` or `/sc <message>` - sends to everyone with
  `universaladmin.chat.staff` (and the console, `chat.staff-chat.log-to-console`).
- `/sc` without a message toggles **staff chat mode**: while it is on,
  everything you type goes to staff chat.
- Or start a normal chat message with **`#`** (`chat.staff-chat.prefix`;
  set it to `""` to disable).

Staff who may not see [who is behind a nick](nick.md#who-sees-the-real-name) read
the nick of whoever writes. The console and
[Discord](../../extensions/discord.md#staff-chat) get the real name, and so does
everybody on a server of the network that still runs an older version.

Staff chat is conversation, not an admin action, so it is not audited.
Muted staff can still use staff chat.

## Chat lock, slow mode, clear

| Command | What it does |
|---|---|
| `/admin chat lock` / `unlock` | While locked, only players with `universaladmin.chat.bypass` can talk |
| `/admin chat slow 5s` / `slow off` | Each player may send one message per interval (max 1h) |
| `/admin chat clear` | Pushes the chat out of view for everyone without bypass (`chat.clear-lines`) |
| `/admin chat status` | Current lock and slow-mode state |

The same is available in `/admin` → **Chat**: the name of each button says how
it is right now, and **Slow mode** asks for one of the usual times or one of
your own. Everyone is told in their own
language when the chat is locked, unlocked, slowed or cleared - and by whom.
All of it is audited.

Both also cover `/me`, and leaving and joining again does not shorten the
slow-mode wait. Lock and slow mode are deliberately not saved - a restart
lifts them.

## Chat protection

Checks what players write, so that staff do not have to watch the chat.

**A new server** has it switched on, with careful rules. **A server that was
updated** has it switched off, so that an update never changes what your
players may write: the console says so once, and `/admin` → **Chat** shows
it. A click there shows the main switch and the rules; `/admin filter on` and
`off` do the same. **Try a text** on that page, or `/admin filter test <text>`,
says what the rules would do with it - nobody else sees the text.

Every rule can be changed or switched off in `/admin` → **Chat** → **Chat
protection** (a click on the rule opens all its settings in one form, the dye
below it switches it on or off), with `/admin settings` or in `config.yml`.

| Rule | Reacts to | What happens |
|---|---|---|
| **Advertising** | Web addresses, invite links and IP addresses, also written like `example . com` or `example (dot) com` | Not sent, staff are told |
| **Blocked words** | The words in [`blocked-words.txt`](#blocked-words) - empty until you add some | Stars instead of the word |
| **Too many messages** | More than 5 messages in 5 seconds. Counting down from 60 or less, one number per message, is one | Not sent |
| **Repeated messages** | The same message, or nearly the same, more than 3 times in 45 seconds. Private messages count per recipient, a message with other numbers in it is another one, and short ones like "gg" may be repeated. One word of thanks or greeting ("welcome", "danke") is fine three times as often | Not sent |
| **Stretched letters** | One letter or sign more than 5 times in a row, except in colour codes such as `#FFFFFF` | Cut to 5 |
| **Capital letters** | At least 70 % capital letters in a message with 10 or more letters. Names of online players do not count | Lower case |

Ordinary sentences are left alone: "ok.dann bis gleich", "3.5 hearts",
"1.21.11", "e.g. this", "where are you from.uk?" and "at 100.64.200.70" are
no addresses, and `ass` on the word list does not match "class". In doubt a
message is sent. That also means that some adverts get through:
`example.fun` may be somebody who forgot a space, "join example.fun" is not.
Names at hosts where every address is somebody's server
(`example.aternos.me`, `example.minehut.gg`) always count.

**What happens to the message** (`reaction`):

- `block` - it is not sent. The player is told why, with a button that puts
  the text back into the chat box.
- `replace` - only what is wrong is changed. Not possible for too many and
  repeated messages.
- `allow` - it is sent anyway. Together with `notify-staff` this is a way to
  watch a rule before you use it.

**Staff** with `universaladmin.chat.protection.notify` are told about rules
with `notify-staff: true`, with the original text and buttons for the mute
form and the profile - at most every 10 seconds per player and rule. Who may
not see real names reads a nicked player's nick. Everybody can switch the
notices off for themselves: `/admin alerts chat-protection off`.

The console and the log file get the same notices, **with what the player
wrote - private messages included**. They stay there for as long as you keep
your log files (`logs/`), however short `keep-violations` is. With
`keep-violations: 0s` they only name the player and the rule.

**Punishing automatically** is off. Set `punish.after` to a number of
violations, `punish.within` to a time, and `punish.template` to the id of a
[punishment template](moderation.md#punishment-templates): the player gets
the template's next step, issued by "Chat protection" - in the history, the
audit log and the staff notice like any other punishment. Then counting
starts again. A message is punished once, even if several rules react to it,
and the same text again within a few seconds does not count again.

Whoever is protected from punishments, by an extension for instance, is
protected from these, too: staff read that the player would have been
punished. **Without such protection your team is punished like everybody
else** - give it `universaladmin.chat.protection.bypass`, which only operators
have from the start.

**Where it checks:** the chat, `/msg`, `/me` and the other commands of
`chat.protection.commands`, signs, books and names given on an anvil. On
signs, books and items only advertising and blocked words count - a sign in
capital letters is just a sign - and only what the player adds: who writes
"hi" below the invite you put on a sign did not write the invite. Never staff
chat, and never players with
`universaladmin.chat.protection.bypass` or the bypass of one rule. A locked
chat, slow mode and mutes come first: what they stop is not checked and is no
violation, also commands, signs and books a muted player cannot use. A
message the protection stops does not count for slow mode.

**Telling staff about an advert works:** a private message to somebody who is
told about violations or may see them (`universaladmin.chat.protection.notify`
or `.manage`) may contain anything. Only too many and repeated messages are
still stopped. This needs the exact name of a player the writer can see, and
who is not nicked - otherwise a message that gets through would give away who
is there. Answers with `/r` are checked as always, because their text does
not say whom they are for; `/report` never is.

**Commands** are listed the way they are typed: `msg <player> <text>` skips
one word and checks the rest, `mail send <player> <text>` only `/mail send`.
Aliases of a listed command and forms like `/minecraft:msg` are recognised on
their own. Add the commands of your plugins, for example
`party chat <text>`.

**Your own addresses:** add your domain to `advertising.allowed`. It also
covers its subdomains and pages; `discord.gg/yourserver` allows only that
invite, `discord.gg` would allow every one.

**Last violations** in the menu lists who wrote what, where, and what
happened to it, for 30 days (`keep-violations`), also on the player's
profile. The list holds the messages themselves, private ones included -
set `keep-violations: 0s` if you do not want that stored, written to the log
or passed on to the other servers of a network. Who may not see real names
reads the name the player had when they wrote it. In a network the list is
shared, so the shortest time of all servers applies to it.

### Blocked words

`plugins/UniversalAdmin/blocked-words.txt`, one entry per line; it is also in
the menu and behind `/admin filter`:

| Entry | Matches |
|---|---|
| `word` | The word on its own |
| `word*` | Also with something after it |
| `*word*` | Also inside other words |
| `two words` | These words next to each other |
| `!word` | Never blocked, even if another entry matches it |
| `regex:...` | A regular expression, compared with the message as typed |

Capital letters do not matter, and simple disguises need no entry of their
own: `b4dw0rd`, `b a d w o r d`, `b.a.d.w.o.r.d`, `baaadword`, `b*dword`,
`bädword`. An umlaut also matches written out ("ö" and "oe").

After editing the file, run `/admin reload`. A line that cannot be used is
named in the log.

**A regular expression may match anywhere**, so `regex:free nitro` is enough;
`.*` before and after it is left out, and stars only cover "free nitro".
Checking cannot hold up the server, however long the list and the text: what
is left of a message or a book after about 50 ms is sent without being
compared with the list. An expression that already takes too long for a
few short messages is switched off until the next reload; staff with
`universaladmin.chat.protection.notify` and the log are told at once.

| Command | What it does |
|---|---|
| `/admin filter` | Every rule: on or off, its limit and what it does |
| `/admin filter test <text>` | Which rules would react to a text, why, and what would be sent |
| `/admin filter add\|remove <word>` | Change the word list |
| `/admin filter list` | The word list |

### With other plugins

- **Chat formatting:** plugins that use Paper's chat event get the changed
  text - UniversalAdmin acts early (priority LOW), they usually later.
- **Plugins with the old Bukkit chat event** (`AsyncPlayerChatEvent`) are
  called before it, whatever the priority. If such a plugin sends the chat
  elsewhere (some Discord bridges), it sends the text as it was typed - also
  that of a blocked message. Use the plugin's Paper chat option if it has
  one.
- **Signed chat** keeps working: a message no rule changes keeps its
  signature. Lower case and cut letters are shown as changed by the server.
  A message with stars is sent as a server message instead, because a changed
  signed message still contains the original.
- If another plugin already filters the chat, switch one of the two off:
  `/admin filter off`.

## Settings

| Setting | Default | Meaning |
|---|---|---|
| `chat.staff-chat.prefix` | `#` | Message prefix that routes to staff chat (max 3 characters, empty = off) |
| `chat.staff-chat.log-to-console` | `true` | Copy staff chat to the console/log |
| `chat.clear-lines` | `100` | Empty lines sent by a clear |
| `chat.protection.enabled` | `true`; `false` when an update adds it | The chat protection as a whole |
| `chat.protection.applies-to.commands`, `.signs`, `.books`, `.anvils` | `true` | Where it checks besides the chat |
| `chat.protection.commands` | `msg <player> <text>`, `me <text>`, ... | Commands that send a message |
| `chat.protection.keep-violations` | `30d` | How long violations are stored (`0s` = not at all, and no texts in the log) |
| `chat.protection.<rule>.enabled` | `true` | One rule: `advertising`, `words`, `flood`, `repeat`, `stretched-letters`, `caps` |
| `chat.protection.<rule>.reaction` | see above | `block`, `replace` or `allow` |
| `chat.protection.<rule>.notify-staff` | `true` for advertising | Tell staff |
| `chat.protection.<rule>.punish.after`, `.within`, `.template` | `0`, `10m`, empty | Punish automatically (`0` = never) |
| `chat.protection.advertising.allowed` | minecraft.net, modrinth.com, curseforge.com, ... | Addresses players may post |
| `chat.protection.flood.messages`, `.within` | `5`, `5s` | Messages per time |
| `chat.protection.repeat.times`, `.within` | `3`, `45s` | How often the same message, per recipient |
| `chat.protection.repeat.similarity`, `.min-letters` | `85`, `5` | From how many percent it is the same; shorter messages do not count |
| `chat.protection.stretched-letters.max` | `5` | Letters in a row |
| `chat.protection.caps.percent`, `.min-letters` | `70`, `10` | Share of capitals; shorter messages do not count |
| `modules.chat` | `true` | Switch the whole module off (restart) |

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.chat.staff` | op | Read and write staff chat |
| `universaladmin.chat.manage` | op | Lock, slow mode, clear |
| `universaladmin.chat.bypass` | op | Not affected by lock/slow mode/clear |
| `universaladmin.chat.protection.notify` | op | Be told about violations |
| `universaladmin.chat.protection.violations` | op | See violations |
| `universaladmin.chat.protection.view` | op | Look at the rules and the blocked words, `/admin filter status`, `list` and `test` |
| `universaladmin.chat.protection.manage` | op | Change the chat protection and the blocked words; comes with the two above |
| `universaladmin.chat.protection.bypass` | op | Not checked at all |
| `universaladmin.chat.protection.bypass.<rule>` | op | Not checked by one rule |
