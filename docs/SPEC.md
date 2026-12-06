# Codex: Vote Party - Spec

Mod id: `codex_vote_party`
Package: `com.tac5studios.codexvoteparty`
Loader: NeoForge 1.21.1 (`[21.1.0,21.2)`), server-side only.
Works stand-alone. Every hook into another mod is optional.

Votes fill a server-wide meter. When the meter is full, a vote party runs for everyone online.

---

## 1. Votes coming in

- Main source: Modded Votifier. It has no vote event, so the mod wraps its vote callback (`VoteStorage.setVoteCallback`) and passes each vote on. Votes count on the meter right away, including votes from offline players.
- Votifier for NeoForge: listens for its `VotifierEvent` on the NeoForge bus.
- Built-in listener (Votifier V1/V2) for servers that run neither. Off by default. The overlap guard keeps it off when another vote mod is listening.
- Existing vote rewards are left alone. The vote mod keeps paying its own per-vote reward; this mod only adds the meter.
- `sites.toml` lists the vote sites (name + link) for `/vote`.

## 2. Meter

- Goal: 50 votes by default, set in `settings.toml`.
- Progress shown on a boss bar, in chat, and with `/voteparty`.
- Optional hologram (Nexus holograms when installed, text display otherwise).
- Votes past the goal carry over to the next party.
- Milestone mini-parties: optional, own switch, OFF by default. Points and the style for each point are set in `settings.toml`.

## 3. Countdown and teleport

- Each style has its own countdown in its style file. 60 seconds when a style file doesn't set one.
- A party runs with as few as one player online. The Boss needs `min_players` online (default 3, `styles/boss.toml`) before it's picked on its own; staff can still start it by hand.
- Party spots: `/voteparty setspot <style>` sets a spot per style (Drop, Piñata, Vault, Boss). Setting the Vault spot places the Vault block.
- During the countdown players get a clickable Join message, or use `/voteparty join`.
- `warmup_seconds` before the teleport. 0 sends players right away. Cancel on move/damage is its own setting.
- When the party ends players go back to where they were.
- Teleport has its own switch.

## 4. Party styles

Each style has its own switch, countdown, settings and reward pool.

### Gift
- Every player gets a Present item.
- Right-click opens a 9-slot window with their rewards. Rolls are set per server, 9 at most, one item per slot.
- The Present is used up once it's empty.
- Presents can be stored and traded before they're opened.
- Full inventory: the Present goes to `/voteparty claim` and the player gets a chat message. It never drops on the ground.

### Drop
- Items rain down around each player at the party spot. Players who aren't at the spot get their share straight to inventory (or claim) when the rain ends.
- Each player only sees and picks up their own drops. The server only sends each player's items to that player.
- Settings: duration, item count, area, reward pool, despawn time.

### Piñata
- Llamas spawn at the party spot, each with a different carpet color: one per 5 players at the spot (`players_per_llama`), up to `llama_count` (5 max).
- They wander around the area. They don't spit, attack or leave the area, and only players can hurt them.
- Health per llama: 50 per player at the spot (`health_per_player`), hard cap 1000.
- Loot drops as they take damage, with a final burst when one breaks. Each player only sees and picks up their own loot.

### Vault
- One vanilla Vault block at the party spot.
- Opened with a Party Key, one item per key, rolled from a 16-item pool.
- Party Keys are normal items. They can be traded or sold and aren't tied to a player.
- A player with several keys can open the Vault once per key.

### Buff
- Potion effects for every player online, wherever they are. No teleport.
- Settings: which effects, level, duration, give all or a random few.

### Boss
- A charged creeper with a glow outline that cycles through rainbow colors and random colored sparkle particles. On Peaceful (which removes creepers) it's a cow instead.
- 8 blocks tall by default (`height` in `styles/boss.toml`, 0 = normal size).
- Its blasts only knock players back. No block damage, no player damage, nobody can die in the fight.
- Loot is shared out by damage dealt, with a base reward for everyone who hit it.
- Time limit. If time runs out the boss despawns and players still get rewards for the damage they did.
- Per-pixel color effect is on hold (needs a client side). Revisit only if someone asks on Discord or GitHub.

### Raffle
- Keeps its own running vote count through every party, however many cycles pass.
- Each vote is one raffle entry.
- When a Raffle party comes up it draws the winners, announces them in chat, then clears the count.
- Offline winners collect through `/voteparty claim`.

## 5. Picking the style

- Modes: fixed, weighted random, rotation, players vote from 3 random styles during the countdown.
- Each milestone can have its own style.
- Combo option: two styles at once (for example Buff + Boss).
- Every mode and the combo option has its own switch in `features.toml`. `settings.toml` picks which mode is in use.

## 6. Rewards

- Parties only. No per-vote rewards.
- Types: items with full data (name, enchants, lore) and min/max amounts, console commands with `{player}`, coins (Elements: Economy / Elements: Vault), titles (Codex: Title Scrolls).
- Every entry has a chance and a rarity. Rarity tiers and weights are set by the owner.
- One pool file per style, milestone and top-voter spot.
- Rank bonus: extra rolls by permission node.
- Everything reloads with `/voteparty reload`.

### Reward auto-detection
- On startup the mod scans installed mods for items that look like rewards (crate keys, coins, currencies, title items).
- Results are written to `detected.toml` (keys, coins, tokens, vouchers, currency, money, cash, scrolls, tickets, crates, loot boxes, credits).
- Owners/OPs get a chat message on login listing what was found.
- `rewards.detect_mods` (mod ids: every item from those mods is listed) and `rewards.detect_words` (extra reward words) extend the scan.
- The setup menu lists top tier vanilla items first (`rewards.vanilla_items` in `settings.toml`), even with detection switched off.
- Setup walkthrough: clickable chat steps that open a chest menu for sorting items into pools.
- Own switch. Can be skipped, and run again later with `/voteparty setup`.

## 7. Who gets rewards

- Everyone online when the party runs.
- `/voteparty claim` holds anything from any style that didn't fit in a player's inventory, with a chat message telling them.

## 8. Streaks and top voters

- Daily vote streaks: optional, OFF by default.
- Monthly top voters on a hologram, placed with `/voteparty sethologram`. Updates as votes come in.
- Monthly prizes for the top spots (top 3 by default), own pool per spot. Offline winners collect through `/voteparty claim`. Own switch. The board resets each month.

## 9. Hooks

All optional. Each is skipped when its mod isn't installed.

| Mod | Use |
|---|---|
| Codex: Fireworks | Firework show when a party starts |
| Elements: Nexus | Holograms (through its `/holo` commands) |
| Elements: Economy / Elements: Vault | Coin rewards |
| Codex: Title Scrolls | Title rewards |
| Elements: Claims | Nothing spawns inside claims |
| Modded Votifier | Vote source (callback wrap) |
| Votifier for NeoForge | Vote source (`VotifierEvent`) |
| Open Parties and Claims | Claim check (`OpenPACServerAPI` claims manager) |
| FTB Chunks | Claim check (`FTBChunksAPI` `ClaimedChunkManager.getChunk`) |

Permissions go through NeoForge's PermissionAPI, so LuckPerms and FTB Ranks work without a hook.
Party announcements go to in-game chat. Nexus has no public way for another mod to post to Discord, so there is no Discord hook.
`/vote` is turned off by the overlap guard when Elements: Nexus is installed (Nexus has its own `/vote`).
Other mod classes are only touched through reflection or loaded when that mod is present.

## 10. Commands

Permission nodes use the mod id as their prefix (NeoForge requires it).

| Command | Permission | Default |
|---|---|---|
| `/vote` | `codex_vote_party.vote` | everyone |
| `/voteparty` | `codex_vote_party.status` | everyone |
| `/voteparty claim` | `codex_vote_party.claim` | everyone |
| `/voteparty join` | `codex_vote_party.join` | everyone |
| `/voteparty top` | `codex_vote_party.top` | everyone |
| `/voteparty start [style\|auto\|random\|vote]` | `codex_vote_party.admin.start` | op 2 |
| `/voteparty switch <style>` | `codex_vote_party.admin.start` | op 2 |
| `/voteparty countdown <seconds>` | `codex_vote_party.admin.start` | op 2 |
| `/voteparty stop [rewards\|norewards] <reason>` | `codex_vote_party.admin.stop` | op 2 |
| `/voteparty pause <reason>` / `resume` | `codex_vote_party.admin.pause` | op 2 |
| `/voteparty queue [clear [reason]]` | `codex_vote_party.admin.queue` | op 2 |
| `/voteparty add <amount>` | `codex_vote_party.admin.add` | op 2 |
| `/voteparty set <amount>` | `codex_vote_party.admin.set` | op 2 |
| `/voteparty setspot <style>` / `removespot <style>` | `codex_vote_party.admin.setspot` | op 2 |
| `/voteparty sethologram <top\|meter>` / `removehologram <top\|meter>` | `codex_vote_party.admin.sethologram` | op 2 |
| `/voteparty fakevote <player> [site]` | `codex_vote_party.admin.fakevote` | op 2 |
| `/voteparty setup [pool]` | `codex_vote_party.admin.setup` | op 3 |
| `/voteparty history [player]` | `codex_vote_party.admin.history` | op 2 |
| `/voteparty cleanup <reason>` | `codex_vote_party.admin.cleanup` | op 3 |
| `/voteparty reload` | `codex_vote_party.admin.reload` | op 3 |

Staff start with no style shows clickable choices (ready styles, Auto, Random, Players vote) and never touches the meter. Stop can pay out what was earned (`rewards`) or skip it (`norewards`). Pause (reason required) puts a running party back in the queue, holds all parties while votes keep counting, and shows an On Hold bar with the reason until resume. Cleanup ends everything and removes every party mob in loaded worlds. A running party past `max_minutes` (default 15) is ended on its own. A break (`break_seconds`, default 60) follows each party, and at most `max_queued` (default 5) parties wait; extra votes stay on the meter. Players are dismounted before party teleports. Server-wide broadcasts by default are only the countdown start (title, chat with Join, countdown bar) and staff stops (title and chat, with the reason); every other notice is off and can be turned on in messages.toml. Reasons are logged. Votes from names that aren't players on this server are disqualified. Starts, ends, stops, rewards and claims go to `history.log` (written in the background), read with `/voteparty history [player]`.

`codex_vote_party.bonus_rolls` is a number node for extra reward rolls (rank bonus). All nodes are registered at startup.

## 11. Config

`config/codex_vote_party/`

- `features.toml` - every on/off switch, overlap guard and `force_on`. Only these need a restart.
- `settings.toml` - meter, milestones, teleport, pick mode, holograms, top voters.
- `styles/<style>.toml` - countdown and settings per style.
- `rewards/<pool>.json` - reward pools.
- `sites.toml` - vote sites.
- `messages.toml` - every message players see.
- `detected.toml` - auto-detection results.

Data: `world/data/codex_vote_party/` (meter, raffle count, claims, top voters, streaks).

## 12. To review later

- Buff style
- Gift style
