# Codex: Vote Party - Staff Guide

How parties move from votes to rewards, and what every staff command does at each step. Written for server owners and anyone running the mod day to day.

## How a party moves along

Every party goes through the same steps:

1. **Queued** - the meter filled (or a milestone was reached, or staff started one). The party waits in the queue.
2. **Waiting** - only when nobody is online. A party runs with as few as one player on.
3. **Countdown** - the countdown from the style file runs. Players can join (teleport to the spot) or vote for the style if the pick mode is `player_vote`.
4. **Running** - the style is happening (llamas out, boss fighting, items raining).
5. **Done** - the history gets a line and the break starts. Players stay where they are, unless the style's `return_after` is on (then players who used Join are sent back).

Rules that apply to the queue:

- **Break:** after a party ends or is stopped, the next one waits `break_seconds` (default 60).
- **Queue limit:** at most `max_queued` parties wait at once (default 5). Votes past that stay on the meter and become a party when there's room, so none are lost.
- **Pause:** while parties are paused, nothing in the queue starts.
- **Staff starts:** a party started by hand with `/voteparty start` skips the pause and the break.
- **Restarts:** the queue, a party counting down, the pause and players' return spots are all saved and picked back up after a restart. A party that was running when the server stopped is not run again.

## Fewer players, fewer choices

A party always runs, even with one player online. The Boss is the only style that needs a crowd: it isn't picked on its own until `min_players` players are online (default 3, in `styles/boss.toml`). Below that, Auto, Random, rotation, fixed and Players vote all skip it and use another style. Any style file can set its own `min_players`. Staff can still start the Boss by hand with `/voteparty start boss`.

## Gift, Buff, Vault and Raffle finish instantly

These four hand everything out the moment they start, so they're only ever "running" for a single tick. Stopping them only matters during their countdown. Once they start, the rewards are given.

Drop, Piñata and Boss run for a while, and that's where the stop options make a difference.

## Commands

All staff commands default to OP level 2 (cleanup is OP 3). Every one has its own permission node, listed in the README.

### `/voteparty start [style|auto|random|vote]`

Starts a party now, without touching the meter.

- **No option:** shows clickable choices in chat, covering every style that can run right now, plus Auto, Random and Players vote. From the console it uses Auto.
- **A style name:** starts that style. Piñata, Vault and Boss need a party spot first (`/voteparty setspot <style>`). Without one, the start is refused.
- **`auto`:** picks the style the normal way, using `mode` in `settings.toml`.
- **`random`:** picks any style that can run.
- **`vote`:** players vote for the style during the countdown, whatever `mode` is set to.

It's refused while another party is counting down or running.

### `/voteparty stop [rewards|norewards] <reason>`

A reason is required. It's everything typed after the option, shown on everyone's screen and in the stop message, and kept in the history. For example `/voteparty stop norewards Started by mistake`. Leave the option out to use `rewards`: `/voteparty stop Boss got stuck in a wall`.

Ends whatever is waiting, counting down or running right now, for good. With the style's `return_after` on, players who used Join are sent back to where they came from. Party mobs are removed, the break starts, and the stop is written to the history. To hold a party and run it again later, use `/voteparty pause` instead.

| Option | When to use it | During a countdown | During Drop | During Piñata | During Boss |
| --- | --- | --- | --- | --- | --- |
| `rewards` (the default) | Something's wrong, but players should keep what they earned | Party is cancelled | The rest of each player's share goes straight to their inventory (or `/voteparty claim`) | Loot already knocked out stays; no final burst; llamas removed | Everyone who hit the boss gets their damage share now; boss removed |
| `norewards` | The party was abused, or started by mistake | Party is cancelled | The rest of the shares are lost | Same as `rewards` (loot already out stays) | No damage payout; boss removed |

### `/voteparty switch <style>`

Changes the style during the countdown. The new style has to be switched on and have a party spot if it needs one. This replaces a player vote if one was running, and clears a combo style if it's the same one. The countdown keeps its time left.

### `/voteparty countdown <seconds>`

Sets the time left on the countdown. `0` starts the party on the next tick. It only works during a countdown.

### `/voteparty pause <reason>` and `/voteparty resume`

Puts vote parties on hold, for example `/voteparty pause Server restart in 5 minutes`. A reason is required.

- **A party in progress:** if one is waiting, counting down or running, it's stopped with no further rewards and goes back to the front of the queue to run again after the resume. With the style's `return_after` on, players at the spot are sent back.
- **What everyone sees:** an on-screen "Vote Party On Hold" title with the reason, a chat line, and a bar at the top of the screen, "Vote Party: 50/50 (On Hold) (<reason>)". The bar shows the full count while a party is held, or the current meter otherwise, and stays until `/voteparty resume`.
- **While paused:** votes keep counting and the meter keeps filling. Full meters still queue parties (up to `max_queued`), but none of them start.
- **Starting one anyway:** `/voteparty start` still works while paused.
- **Resume:** `/voteparty resume` removes the bar and lets the queue run again; a held party starts after the usual break.
- **Restarts:** the pause, its reason and the bar come back after a restart, until `/voteparty resume`.
- **Milestones stay milestones:** a held milestone party keeps its milestone tag.
- **Loot isn't taken back:** anything already handed out (Drop items picked up, Piñata loot knocked out) stays with the players, and the rerun gives full rewards again. Pause before a party starts if you don't want double loot.

### `/voteparty queue` and `/voteparty queue clear [reason]`

- **`queue`:** lists the waiting parties in order, marked when they're milestones or started by staff.
- **`queue clear`:** removes every waiting party. The reason is kept in the history. The votes that filled them are already spent, so the meter isn't refunded. Use `/voteparty add <amount>` to give some back if needed.

### `/voteparty cleanup <reason>`

A reason is required, the same as for stop. Cleanup is never announced to players; the reason only goes in the history.

The emergency button, for when something is stuck (a llama that won't leave, a boss that outlived its party, glow colors left on the scoreboard).

- **The party:** ends whatever is running, with no rewards.
- **Party mobs:** removes every Piñata llama and boss in every loaded world. Any in unloaded chunks are removed when those chunks load.
- **Leftovers:** clears the boss glow teams and sends back any player still waiting to go back from a party with `return_after` on.

### `/voteparty history [player]`

- **No player:** shows the last 10 lines of the party history.
- **With a player:** shows the last 10 lines that name that player.

The history lists every party start (with how it was picked and how many players were online), end, staff stop, reward, Party Key handout and claim, plus every vote that was disqualified.

The full file is `world/data/codex_vote_party/history.log`, and it rolls over to `history.log.1` at 5 MB.

### `/voteparty setspot hub`

Sets a central hub, for a party area that's shared by several styles. With a hub set, Join sends players to the hub for every party instead of each style's own spot. Each style still runs at its own spot: llamas spawn at the Piñata spot, the Boss at the Boss spot and the Vault block stays where it is. A Piñata or Boss with no spot of its own runs at the hub, so one hub can cover both. The Vault always needs its own spot, since that's where its block is. The Piñata counts players near its spot and near the hub when it sizes the llamas. `use_hub = false` in `settings.toml` ignores the hub without removing it, and `/voteparty removespot hub` removes it.

### `/voteparty setspot knockout`

Sets the knockout spot for the Boss. A fireball that would take a player's last heart sends them here with half a heart instead. They keep every reward they already got (strike rewards included) but are out of the boss loot when it's beaten. While the Boss runs, the spot is a restoration area: players within `restore_radius` blocks get Regeneration at `restore_level` (both in `styles/boss.toml`). Knocked out players can't walk back into the fight: moving more than `hold_radius` blocks from the spot (default 8) puts them back on it, until the fight is over (`hold = false` turns this off). Put it somewhere players can watch the fight from, or head home from. With no knockout spot set, knocked out players go back where they came from. `knockout = false` in `styles/boss.toml` turns knockouts off (players stay in at half a heart).

### `/voteparty removespot <style>` and `/voteparty removehologram <top|meter>`

- **`removespot`:** deletes a party spot (a style, `hub` or `knockout`). For Vault, it also removes the Vault block and its hologram. Until a new spot is set, that style is never picked, unless a hub is set and the style can run there.
- **`removehologram`:** deletes the top voters or meter hologram.

## The party Vault

- **Hologram:** "Party Vault" floats over the Vault. Change it with `hologram` in `styles/vault.toml`: one line of text per entry, each in its own quotes, e.g. `hologram = ["&6&lParty Vault", "&7Right-click with a {key}"]` (`{key}` is the Party Key name). `hologram = []` turns it off. Run `/voteparty reload` to update it.
- **Heights:** `hologram_height` and `item_height` in `styles/vault.toml` set how high the hologram text and the spinning item sit, in blocks above the bottom of the Vault block (defaults 2.5 and 1.75).
- **Opening:** each Party Key opens the Vault once. Items cycle above it, slow down and land on the reward, then it goes to the player. `animation = false` in `styles/vault.toml` gives the reward straight away instead.
- **One at a time:** while a player's Vault is spinning, more clicks don't use another key.
- **Nothing is lost:** a reward still spinning when the server stops is handed out, and a player who logs off mid-spin gets it in `/voteparty claim`.

## Adding your own items

- **Items you made:** hold it and run `/voteparty additem <pool> [rarity]`. An exact copy goes into `rewards/<pool>.json` (name, lore, enchantments, model, custom data, modded components), in the amount you're holding.
- **Datapack items:** add a `loot` entry pointing at the pack's loot table, e.g. `{ "type": "loot", "table": "mypack:items/fire_sword", "rarity": "epic" }`. Whatever the table gives becomes the reward, with the pack's own randomness. Holding one of the pack's items and using `additem` works too, for one fixed copy.
- **Anything else:** a `command` entry runs any command, e.g. a pack's give function (`execute as {player} run function mypack:give/fire_sword`). Command rewards skip the full-inventory claim and the Vault spin, so items are better as `additem` or `loot`.

## Strike rewards

Every hit on a Piñata llama or the Boss gives the player a strike reward straight to their inventory. The item is up to you:

- **Item, name and amount:** `[strike_reward]` in `settings.toml`. `item` takes any item id (vanilla or from a mod), `name` is the name shown on it, and `amount` is how many per hit. The default is an amethyst shard named Crystal Shard.
- **On or off:** `pinata_strike_reward` and `boss_strike_reward` in `features.toml` (restart needed).
- **Telling them apart:** strike rewards are marked by the mod, so they don't stack with plain items of the same kind. That makes them usable as their own currency.

## Premium currency

With `premium_currency` on in `features.toml`, players keep a balance (Crystal Shards by default; name, color and options under `[currency]` in `settings.toml`).

- Strike rewards stay items by default. With `strikes = true` they go straight into the balance instead.
- Players check it with `/shards`, and `/shards deposit` turns strike reward items they already have into balance.
- `/voteparty shards check <player>` shows a balance. `give`, `take` and `set <player> <amount>` change it, offline players included. Every change is written to the history.
- Reward pools can hand it out with `"type": "shards"`.
- With Elements: Vault installed it's the currency `codex_vote_party:shards` in economy shops.

## What everyone sees

Only two things go to the whole server by default:

1. **A party starting its countdown.** It shows as a title on everyone's screen ("Vote Party!" with the style and time), a chat line with the Join button (and the style vote buttons in Players vote mode), and a countdown bar at the top of the screen that drains until the party starts.
2. **Staff stopping a party** with `/voteparty stop`, or putting parties on hold with `/voteparty pause` (not `cleanup`, which is silent). It shows as a title on everyone's screen and a chat line. If staff typed a reason, the reason is shown.

The vote count is never posted in chat. Once the meter is within `show_within` votes of the goal (default 10), the meter bar appears at the top of the screen with the count on it ("Vote Party: 47/50"). When the meter hits the goal, the party's countdown starts.

Everything else (party start and end, boss and piñata notices, raffle winners, pauses and so on) is off by default. Winners of the raffle and the monthly top get a private message instead.

Every message is in `messages.toml` (reload with `/voteparty reload`). Messages that are off are set to `""`; put text back in to turn one on. Extra countdown reminders in chat can be added with `announce_at` in `settings.toml` (for example `[30, 10]`), and the countdown bar has its own switch (`countdown_bar` in `features.toml`) and color (`countdown_bar_color`).

## Safety nets that run on their own

- **Config mistakes:** a line with a mistake in it (a missing quote, say) is skipped and the console names the file and line number. Everything else in that file still loads.
- **Time cap:** a running party that lasts longer than `max_minutes` (default 15) is ended with rewards, and the console says so.
- **Errors:** if one style errors, it's cleaned up and ended, and any other style in the same party (combo) keeps going.
- **Leftover mobs:** party llamas and bosses left behind by a crash are removed as soon as they load.
- **Players who log out at a party:** with the style's `return_after` on, they're sent back where they came from the next time they log in.
- **Unknown vote names:** votes from names that aren't players on the server are disqualified and logged.
- **Missing spots:** a style missing its party spot is never picked, and online staff get a chat message saying which spot is missing.
