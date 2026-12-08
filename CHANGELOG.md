# Codex: Vote Party changelog

## 1.0.1

- Central party hub: `/voteparty setspot hub`. Join sends players to the hub for every party, and the Piñata and Boss run there when they have no spot of their own. `use_hub` in `settings.toml`.
- Health bars at the top of the screen during the Piñata and Boss fights, one for each Piñata llama.
- A beaten Boss or Piñata llama swells up like a creeper about to blow and pops like a party balloon with confetti instead of falling over. `pop` in each style file.
- A few fireworks go off when the Boss is beaten. `fireworks` in `styles/boss.toml`.
- Knocked out players stay in the knockout area until the Boss fight is over. `hold` and `hold_radius` in `styles/boss.toml`.
- Protection for the Boss and Piñata llamas: less damage from players' hits, 4% per level. `protection` in each style file.
- More than one Boss at once, a fixed number or one per so many players. `bosses`, `players_per_boss` and `max_bosses` in `styles/boss.toml`. `boss_bar`, `boss_bar_color` and `boss_bar_range` in each style file.
- Premium currency: a balance for each player (Crystal Shards by default). Strike rewards can go straight into it (`strikes`, off by default), reward pools can hand it out (`"type": "shards"`), and players check it with `/shards`. `/shards deposit` turns strike reward items into balance. Staff use `/voteparty shards check|give|take|set`. With Elements: Vault installed it's registered as a currency, so economy shops can charge it. `premium_currency` in `features.toml`, options under `[currency]` in `settings.toml`.

## 1.0.0

- First release.
