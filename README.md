# Codex: Vote Party

Votes fill a server-wide meter. When the meter is full, a vote party runs for everyone online. Seven party styles, all configurable, all switchable.

Server-side only.

## Versions

Every jar has the same features, configs and commands. Grab the one for your Minecraft version.

| Minecraft | Jar |
| --- | --- |
| 1.21.1 | `codex_vote_party-<version>.jar` |
| 1.21.3 - 1.21.10 | `codex_vote_party-<version>-1.21.3-10.jar` |
| 1.21.11 | `codex_vote_party-<version>-1.21.11.jar` |
| 26.1.x | `codex_vote_party-<version>-26.1.jar` |
| 26.2.x | `codex_vote_party-<version>-26.2.jar` |
| 26.3.x | `codex_vote_party-<version>-26.3.jar` |

## Where votes come from

- **Modded Votifier**: Vote Party listens to every vote it gets, online or offline, and counts it on the meter right away. Votifier keeps handing out its own per-vote rewards exactly as before.
- **Votifier for NeoForge**: listens for its vote event.
- **No vote mod**: switch on `builtin_listener` in `features.toml`. It takes Votifier V1 (RSA) and V2 (token) votes. The public key and token are written to `config/codex_vote_party/listener/`. The overlap guard keeps it off while another vote mod is installed.
- If a vote mod can't be hooked, add `voteparty fakevote {player}` to its command list instead.

## The meter

- Goal of 50 votes by default (`settings.toml`). Votes past the goal carry over to the next party.
- Shown on a boss bar once the party is within `show_within` votes (default 10), with `/voteparty` any time, and optionally as a hologram (`/voteparty sethologram meter`). The count is never posted in chat.
- Milestones (off by default): mini-parties partway up the meter, e.g. `"25=buff"`.
- A full meter starts a party with as few as one player online. The Boss needs `min_players` online (default 3, in `styles/boss.toml`) before it's picked on its own; staff can still start it by hand.

## Party styles

Every style has its own switch in `features.toml`, its own file in `config/codex_vote_party/styles/` (countdown and settings) and its own reward pool in `config/codex_vote_party/rewards/`. Everyone online when the party runs gets rewards.

| Style | What happens |
| --- | --- |
| Gift | Every player gets a Present. Right-click it to open a 9-slot window of rewards. It's used up once it's empty, and can be stored or traded before that. |
| Drop | Items rain down around each player wherever they are, no teleport needed. Each player only sees and picks up their own. Anything that hasn't fallen when the rain ends goes straight to their inventory. |
| Piñata | Llamas, each wearing a different carpet, wander the piñata spot. One llama per 5 players at the spot (up to 5), each with 50 health per player (hard cap 1000), twice normal size and 25% faster with a rainbow glow and sparkles like the Boss (`rainbow_glow`), all set in `styles/pinata.toml` (size, speed, knockback, health and protection are at the top). Hitting one knocks out loot only you can see, with a final burst when it breaks. Each llama has its own health bar at the top of the screen, named after its carpet color. A broken llama swells up like a creeper about to blow, then pops like a party balloon with confetti. They don't spit, can't be ridden, and only players can hurt them. |
| Vault | Every player gets Party Keys. Each key opens the party Vault block once for one item from a 16-item pool: items cycle above the Vault, slow down and land on the reward. A hologram over the Vault shows "Party Vault" (`hologram` in `styles/vault.toml`, one line of text per entry). Keys can be traded or sold, and a normal trial key never opens it. |
| Buff | Potion effects for everyone online, wherever they are. |
| Boss | An 8-block-tall charged creeper (a cow on Peaceful) with a rainbow glow and sparkles. It never explodes and its blasts only knock players back, but it throws ghast fireballs at up to 5 random players every 3 seconds (normal damage, no block damage). A fireball that would take a player's last heart knocks them out instead: they go to the knockout spot with half a heart, keep what they earned, and are out of the boss loot. Loot is shared out by damage dealt among the players still in. A health bar at the top of the screen shows the boss's health. When it's beaten it swells up like a creeper about to blow, pops like a party balloon with confetti, and a few fireworks go off. Its size, speed, knockback, health and protection (less damage from hits) are set at the top of `styles/boss.toml`, plus more than one boss at once: a fixed number, or one per so many players. |
| Raffle | Every vote since the last raffle is one entry, however many parties ran in between. Winners are drawn, then the entries are cleared. |

## Countdown and teleport

- Each style's countdown is set in its style file (60 seconds when a file doesn't set one).
- Staff set a spot per style with `/voteparty setspot <style>` (Piñata, Vault, Boss). For Vault this also places the Vault block.
- `/voteparty setspot hub` sets a central hub, for when one party area is shared by several styles. With a hub set, Join sends players to the hub for every party. Each style still runs at its own spot, and the Piñata or Boss runs at the hub when it has no spot of its own. The Vault always needs its own spot for its block. `use_hub = false` in `settings.toml` ignores the hub.
- `/voteparty setspot knockout` sets where knocked out Boss fighters go. While the Boss runs it's a restoration area: players near it get their hearts back fast (`restore_radius` and `restore_level` in `styles/boss.toml`), and knocked out players can't walk back into the fight until it's over (`hold` and `hold_radius`).
- During the countdown players get a clickable Join message, or use `/voteparty join`. `warmup_seconds` in `settings.toml` (0 = right away), with cancel on move/damage as their own settings.
- Players stay at the party spot when it ends, so they can pick up loot and leave on their own. `return_after = true` in a style's file (Piñata, Vault, Boss) sends players who used Join back to where they were instead.

## Picking the style

`mode` in `settings.toml`: `fixed`, `random` (weighted), `rotation`, or `player_vote` (players vote from 3 styles during the countdown). Each mode also has its own switch. `combo` (off by default) runs a second style alongside, e.g. Buff with every party.

## Rewards

One file per pool in `config/codex_vote_party/rewards/`:

```json
{
  "rolls": 3,
  "entries": [
    { "type": "item", "item": "minecraft:diamond", "min": 1, "max": 3, "rarity": "rare" },
    { "type": "command", "command": "give {player} minecraft:cake", "rarity": "common" },
    { "type": "coins", "amount": 100, "rarity": "uncommon" },
    { "type": "shards", "min": 5, "max": 20, "rarity": "rare" },
    { "type": "title", "title": "lucky", "rarity": "epic" },
    { "type": "loot", "table": "mypack:items/fire_sword", "rarity": "epic" }
  ]
}
```

- `item` takes the same syntax as `/give`, components included.
- `command` runs from the console; `{player}` and `{uuid}` are filled in. Crate keys from any crate mod work this way.
- `coins` go through Elements: Vault. `shards` adds to the premium currency balance (min/max is the amount). `title` gives a Codex: Title Scrolls scroll.
- `loot` rolls a loot table from any datapack or mod (or vanilla, e.g. `minecraft:chests/end_city_treasure`) and gives what comes out as normal reward items. This is the way to hand out a datapack's own custom items, with the pack's own random enchantments and rolls.
- `stack` is an exact copy of an item, written by `/voteparty additem`.

### Your own custom items

Hold the item (one you built with commands, a datapack item, a renamed or enchanted item, anything from a mod) and run `/voteparty additem <pool> [rarity]`. An exact copy goes into that pool: name, lore, enchantments, model, custom data and modded components, in the amount you're holding. Rarity defaults to `common`.
- A rarity is picked first (weights in `settings.toml`, add your own tiers there), then an entry inside it. `weight` and `chance` (0-1) are optional.
- `codex_vote_party.bonus_rolls` is a number permission for extra rolls per party (capped by `max_bonus_rolls`).
- Anything that doesn't fit a full inventory waits in `/voteparty claim`, with a chat message saying so.

### Strike rewards

Every hit on a Piñata llama or the Boss puts a strike reward straight into the player's inventory (or at their feet when it's full). It's your choice of item: set it under `[strike_reward]` in `settings.toml`.

```toml
[strike_reward]
# Any item id, from vanilla or any mod
item = "minecraft:amethyst_shard"
# The name shown on the item
name = "&d&lCrystal Shard"
# How many per hit
amount = 1
```

The default is an amethyst shard named Crystal Shard. Each style has its own on/off switch in `features.toml` (`pinata_strike_reward`, `boss_strike_reward`). Strike rewards are marked by the mod, so they don't stack with plain items of the same kind and can be used as their own currency.

### Premium currency

Turn on `premium_currency` in `features.toml` (restart) for a balance each player keeps, Crystal Shards by default:

- Strike rewards stay items by default. `strikes = true` under `[currency]` puts them straight into the balance instead (the amount per hit is still `[strike_reward] amount`). A line above the hotbar shows each one (`shards_strike` in `messages.toml`, empty turns it off).
- Reward pools can hand it out with `"type": "shards"`.
- `/shards` shows the balance. `/shards deposit` turns strike reward items in the inventory into balance (`deposit` under `[currency]`).
- With Elements: Vault installed it's registered as the currency `codex_vote_party:shards`, so economy shops can charge it.

```toml
[currency]
name = "Crystal Shards"
name_one = "Crystal Shard"
color = "&d"
symbol = ""
strikes = false
deposit = true
```

Balances are saved in `world/data/codex_vote_party/shards.json`.

### Reward setup

At start the mod looks through every installed mod for items that look like rewards (keys, coins, tokens, vouchers, scrolls, tickets...) and lists them in `detected.toml`. To list a mod the scan misses, add its mod id to `detect_mods` in `settings.toml` (every item from that mod shows), or add words to `detect_words` (e.g. `"gem"`). The setup menu also lists top tier vanilla items (netherite, diamonds, elytra, totems, enchanted golden apples, nether stars and more), set by `vanilla_items` in `settings.toml`. Owners get a login message with a button: pick a pool in chat, then click items in the chest menu to add them (they glow once they're in) or take them out.

## Top voters and streaks

- Monthly top voters on a hologram, placed with `/voteparty sethologram top`. It updates as votes come in.
- Monthly prizes for the top spots (`rewards/top_1.json`, `top_2.json`, ...). Offline winners get theirs through `/voteparty claim`. The board resets each month.
- Daily vote streaks (off by default): a reward from `rewards/streak.json` every `reward_every` days, with grace days.

Holograms use Elements: Nexus holograms when Nexus is installed, and plain text displays otherwise.

## Commands and permissions

| Command | Permission | Default |
| --- | --- | --- |
| `/vote` | `codex_vote_party.vote` | everyone |
| `/voteparty` | `codex_vote_party.status` | everyone |
| `/voteparty claim` | `codex_vote_party.claim` | everyone |
| `/voteparty join` | `codex_vote_party.join` | everyone |
| `/voteparty top` | `codex_vote_party.top` | everyone |
| `/shards` | `codex_vote_party.shards` | everyone |
| `/shards deposit` | `codex_vote_party.shards.deposit` | everyone |
| `/voteparty shards check <player>` / `give\|take\|set <player> <amount>` | `codex_vote_party.admin.shards` | OP 2 |
| `/voteparty start [style\|auto\|random\|vote]` | `codex_vote_party.admin.start` | OP 2 |
| `/voteparty switch <style>` | `codex_vote_party.admin.start` | OP 2 |
| `/voteparty countdown <seconds>` | `codex_vote_party.admin.start` | OP 2 |
| `/voteparty stop [rewards\|norewards] <reason>` | `codex_vote_party.admin.stop` | OP 2 |
| `/voteparty pause <reason>` / `resume` | `codex_vote_party.admin.pause` | OP 2 |
| `/voteparty queue [clear [reason]]` | `codex_vote_party.admin.queue` | OP 2 |
| `/voteparty add <amount>` | `codex_vote_party.admin.add` | OP 2 |
| `/voteparty set <amount>` | `codex_vote_party.admin.set` | OP 2 |
| `/voteparty setspot <style\|hub\|knockout>` / `removespot <style\|hub\|knockout>` | `codex_vote_party.admin.setspot` | OP 2 |
| `/voteparty sethologram <top\|meter>` / `removehologram <top\|meter>` | `codex_vote_party.admin.sethologram` | OP 2 |
| `/voteparty fakevote <player> [site]` | `codex_vote_party.admin.fakevote` | OP 2 |
| `/voteparty setup [pool]` | `codex_vote_party.admin.setup` | OP 3 |
| `/voteparty additem <pool> [rarity]` | `codex_vote_party.admin.setup` | OP 3 |
| `/voteparty history [player]` | `codex_vote_party.admin.history` | OP 2 |
| `/voteparty cleanup <reason>` | `codex_vote_party.admin.cleanup` | OP 3 |
| `/voteparty reload` | `codex_vote_party.admin.reload` | OP 3 |

All nodes are registered at start through the NeoForge permission API, so LuckPerms, FTB Ranks or Elements: Nexus can hand them out. `/vote` turns itself off when Elements: Nexus is installed, since Nexus has its own.

### Staff controls

The full staff guide, covering what every command does at each step of a party, is in [docs/STAFF.md](docs/STAFF.md).

- `/voteparty start` with nothing after it lists every style that can run right now, plus Auto, Random and Players vote, as clickable choices. Staff-started parties never touch the meter.
- `/voteparty stop` ends the countdown or the running party. `rewards` (the default) pays out what players earned so far and `norewards` doesn't. A reason is required.
- `/voteparty switch <style>` changes the style during the countdown, and `/voteparty countdown <seconds>` changes the time left (0 starts it now).
- Only two things are broadcast to everyone by default: a party starting its countdown (on-screen title, chat line with the Join button, and a countdown bar) and staff stopping a party (on-screen title and chat, with the reason if one was typed). Reasons after stop, pause, queue clear and cleanup are kept in the history. Every other notice is off in `messages.toml` and can be turned back on.
- `/voteparty pause <reason>` puts parties on hold: a party in progress goes back to the front of the queue, nothing starts until `/voteparty resume`, and everyone sees an On Hold bar with the reason. A party staff start by hand still runs.
- `/voteparty queue` lists the waiting parties, and `queue clear` empties it.
- `/voteparty cleanup` is the emergency button: it ends everything with no rewards, removes every party mob in loaded worlds and, with `return_after` on, sends players back.
- A running party that goes past `max_minutes` in `settings.toml` (default 15) is ended on its own, and a style that errors is cleaned up without stopping the others.
- Styles that need a spot (Piñata, Vault, Boss) are never picked until their spot is set. Starting one by hand without a spot is refused.
- After a party there's a break (`break_seconds`, default 60) before the next one starts, and at most `max_queued` parties (default 5) wait at once. Extra votes stay on the meter until there's room, so none are lost.
- Players are taken off horses, boats and minecarts before any party teleport.
- Votes from names that don't match a player on this server (online, seen since install, or in `usercache.json`) are disqualified: they don't fill the meter or count for the raffle, top voters or streaks.
- Every party start, end, stop, reward and claim is written to `world/data/codex_vote_party/history.log`. `/voteparty history [player]` shows the last 10 lines (or the last 10 naming that player).

## Config

`config/codex_vote_party/`

- `features.toml`: every on/off switch, plus the overlap guard and `force_on`. Only this file needs a restart.
- `settings.toml`: meter, milestones, countdown, teleport, pick mode, rarities, Present and Party Key items, premium currency, streaks, top voters, fireworks show, built-in listener.
- `styles/<style>.toml`: countdown and settings per style.
- `rewards/<pool>.json`: reward pools.
- `sites.toml`: vote sites for `/vote`.
- `messages.toml`: every message players see.
- `detected.toml`: reward items found in installed mods (written at start).

Everything except `features.toml` reloads with `/voteparty reload`. When an update adds new settings or messages, they're added to your existing files on start (with their comments) without changing anything you've set. A line with a mistake in it (a missing quote, say) is skipped and named in the console; the rest of that file still loads. Saved data is in `world/data/codex_vote_party/data.json`.

## Hooks

All optional. Each is skipped when its mod isn't installed.

- Hooks into Codex: Fireworks (a show when a party starts, `fireworks.show` in `settings.toml`)
- Hooks into Elements: Nexus (holograms)
- Hooks into Elements: Vault (coin rewards, and the premium currency as a Vault currency)
- Hooks into Codex: Title Scrolls (title rewards)
- Hooks into Modded Votifier and Votifier for NeoForge (votes)
- Hooks into Elements: Claims, Open Parties and Claims and FTB Chunks (Piñata llamas never spawn inside claims, unless the party spot itself is in one; party loot is never blocked by claim protection)

## Building

All jars land in `build/libs/`.

- 1.21.1: `gradlew build`
- 1.21.3 and up: `gradlew -p versions assemble` (the 26.x jars need JDK 25; Gradle downloads it if it's missing)

The 1.21.1 code is in `src/`. The newer versions share the code in `versions/common`; the calls that differ per version are in `versions/v3`, `v5`, `v6`, `v9`, `v11` and `v26`, and the rename lists for 1.21.11 and 26.x are in `versions/common11` and `versions/mc26_*`.

## License

Free to use in any modpack, paid or free, with credit to **Telmarine**. Not for resale or repackaging as a paid product on its own. See [LICENSE](LICENSE).
