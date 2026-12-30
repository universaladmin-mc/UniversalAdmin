# UniversalAdmin Vault

Source and releases: [universaladmin-mc/universaladmin-vault](https://github.com/universaladmin-mc/universaladmin-vault).

The official extension for [Vault](https://www.spigotmc.org/resources/vault.34315/):
a player's money and group on their profile, and staff can give, take and
set money - with the reason and both balances in the audit log.

## Setup

1. Install Vault 1.7 or newer and an economy plugin that works with it, for
   example EssentialsX. Vault itself keeps no money and no groups, it only
   passes on what other plugins know.
2. Put `universaladmin-vault-<version>.jar` from the
   [GitHub releases](https://github.com/universaladmin-mc/universaladmin-vault/releases) into
   `plugins/` (it needs UniversalAdmin 2.3 or newer).
3. Restart. `/admin modules` lists **Vault**.

Groups and prefixes come from a permission plugin that works with Vault and
has groups, for example LuckPerms. Without one the balance is still there.

## Profile and money page

**Money & group** on a player's profile (`/admin` → Players) shows the
balance, the group and the prefix, also for players who are offline. If there
is no economy plugin, or it does not answer, the profile says so.

A click opens the money page: buttons to give, take and set money, and - for
those who may read the audit log - the last changes by staff with their
reasons.

## Commands

| Command | What it does |
|---|---|
| `/admin money <player>` | Opens the money page; the console gets balance, group and prefix |
| `/admin money <player> give <amount> [reason]` | Adds to the balance |
| `/admin money <player> take <amount> [reason]` | Subtracts from it |
| `/admin money <player> set <amount> [reason]` | Makes it this amount |

`/admin balance` and `/admin eco` do the same. `/money` and `/eco` stay with
your economy plugin. A large amount needs `confirm` as the last word.

Amounts are digits with a point or a comma before the decimals: `1250`,
`12.50`, `12,50`. `1.000`, `1,000` and `10 000` are refused rather than
guessed. The same goes for a reason that starts with three digits right
behind a short amount: write `give 5 for 100 kills`, not `give 5 100 kills`.

## Permissions

| Node | Default | Meaning |
|---|---|---|
| `universaladmin.vault.view` | op, and everybody with `universaladmin.players.view` | See balance, group and prefix |
| `universaladmin.vault.give` | op | Give money |
| `universaladmin.vault.take` | op | Take money |
| `universaladmin.vault.set` | op | Set a balance |

Whoever may open profiles sees the balance there, so all of UniversalAdmin's
[staff ranks](../user/team.md) can. To hide it from somebody, set
`universaladmin.vault.view` to `false` for them. Of the ranks only the owner has
the other three, because money is easily given away; each of them includes the
first. That is so with UniversalAdmin 2.6 or newer, after an update once you
[say so](../user/team.md#give-more-or-less). Staff only reach players whom
their rank lets them act against.

## Settings

In-game under `/admin` → Settings → vault, or in `config.yml`. They count at
once.

| Key | Default | Meaning |
|---|---|---|
| `vault.confirm-above` | `10000` | Ask before more money than this is given, taken or set at once; `0` never asks |
| `vault.require-reason` | `false` | No change without a reason |
| `vault.allow-debt` | `false` | Staff can take more than a player has - if the economy plugin allows a negative balance |
| `vault.timeout` | `5s` | How long to wait for the economy or permission plugin (1s - 60s) |

## Audit log

Every change has an entry: who, how much, why, and the balance before and
after. If the economy plugin breaks off in the middle of a change, nobody can
say whether the money has moved. Staff are told so, and the entry says
`unclear` instead of the balance after it.

## Limits

- The economy plugin has the last word: its own limits stay in force, and its
  reason for refusing is shown.
- What is shown and changed is the main currency, the one every plugin gets
  from Vault. There are no banks and no second currencies.
- There is no list of the richest players: Vault cannot answer that. Your
  economy plugin has a command for it, usually `/baltop`.
- Groups are only shown. To change them, use your permission plugin.
- Groups can differ from world to world. The one shown is for the world the
  player is in, or the main world if they are offline.
- Giving money to somebody without an account opens one - but not for a player
  who has only been on other servers of the network.
