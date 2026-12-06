# Codex: Vote Party - Staff Guide

How parties move from votes to rewards, and what every staff command does at each step. Written for server owners and anyone running the mod day to day.

## How a party moves along

Every party goes through the same steps:

1. **Queued** - the meter filled (or a milestone was reached, or staff started one). The party waits in the queue.
2. **Waiting** - only when nobody is online. A party runs with as few as one player on.
3. **Countdown** - the countdown from the style file runs. Players can join (teleport to the spot) or vote for the style if the pick mode is `player_vote`.
4. **Running** - the style is happening (llamas out, boss fighting, items raining).
5. **Done** - players at the spot are sent back, the history gets a line, and the break starts.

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
- **A style name:** starts that style. Drop, Piñata, Vault and Boss need a party spot first (`/voteparty setspot <style>`). Without one, the start is refused.
- **`auto`:** picks the style the normal way, using `mode` in `settings.toml`.
- **`random`:** picks any style that can run.
- **`vote`:** players vote for the style during the countdown, whatever `mode` is set to.

It's refused while another party is counting down or running.

### `/voteparty stop [rewards|norewards] <reason>`

A reason is required. It's everything typed after the option, shown on everyone's screen and in the stop message, and kept in the history. For example `/voteparty stop norewards Started by mistake`. Leave the option out to use `rewards`: `/voteparty stop Boss got stuck in a wall`.

Ends whatever is waiting, counting down or running right now, for good. Players at a party spot (including anyone who joined during the countdown) are sent back to where they came from. Party mobs are removed, the break starts, and the stop is written to the history. To hold a party and run it again later, use `/voteparty pause` instead.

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

- **A party in progress:** if one is waiting, counting down or running, it's stopped with no further rewards and goes back to the front of the queue to run again after the resume. Players at the spot are sent back.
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
- **Leftovers:** clears the boss glow teams and sends every player at a party spot back.

### `/voteparty history [player]`

- **No player:** shows the last 10 lines of the party history.
- **With a player:** shows the last 10 lines that name that player.

The history lists every party start (with how it was picked and how many players were online), end, staff stop, reward, Party Key handout and claim, plus every vote that was disqualified.

The full file is `world/data/codex_vote_party/history.log`, and it rolls over to `history.log.1` at 5 MB.

### `/voteparty removespot <style>` and `/voteparty removehologram <top|meter>`

- **`removespot`:** deletes a party spot. For Vault, it also removes the Vault block. Until a new spot is set, that style is never picked.
- **`removehologram`:** deletes the top voters or meter hologram.

## What everyone sees

Only two things go to the whole server by default:

1. **A party starting its countdown.** It shows as a title on everyone's screen ("Vote Party!" with the style and time), a chat line with the Join button (and the style vote buttons in Players vote mode), and a countdown bar at the top of the screen that drains until the party starts.
2. **Staff stopping a party** with `/voteparty stop`, or putting parties on hold with `/voteparty pause` (not `cleanup`, which is silent). It shows as a title on everyone's screen and a chat line. If staff typed a reason, the reason is shown.

The vote count is never posted in chat. Once the meter is within `show_within` votes of the goal (default 10), the meter bar appears at the top of the screen with the count on it ("Vote Party: 47/50"). When the meter hits the goal, the party's countdown starts.

Everything else (party start and end, boss and piñata notices, raffle winners, pauses and so on) is off by default. Winners of the raffle and the monthly top get a private message instead.

Every message is in `messages.toml` (reload with `/voteparty reload`). Messages that are off are set to `""`; put text back in to turn one on. Extra countdown reminders in chat can be added with `announce_at` in `settings.toml` (for example `[30, 10]`), and the countdown bar has its own switch (`countdown_bar` in `features.toml`) and color (`countdown_bar_color`).

## Safety nets that run on their own

- **Time cap:** a running party that lasts longer than `max_minutes` (default 15) is ended with rewards, and the console says so.
- **Errors:** if one style errors, it's cleaned up and ended, and any other style in the same party (combo) keeps going.
- **Leftover mobs:** party llamas and bosses left behind by a crash are removed as soon as they load.
- **Players who log out at a party:** they're sent back where they came from the next time they log in.
- **Unknown vote names:** votes from names that aren't players on the server are disqualified and logged.
- **Missing spots:** a style missing its party spot is never picked, and online staff get a chat message saying which spot is missing.
