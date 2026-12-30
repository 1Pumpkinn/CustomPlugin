# Daily contracts

Every player gets `contracts.per-day` (3) random contracts at midnight in `contracts.timezone`, works on them just by playing
and claims a reward for each finished one from the **Contracts NPC**. Unfinished contracts are gone at midnight.

## The NPC

`/contracts` can't be typed in chat (same as `/shop` and `/advent`, see `ShopCommandGuard`). Add the command to your NPC plugin
(FancyNpcs or similar): `contracts` run as the player, or `contracts %player%` run from the console. `/contracts <player>`
also works from the console. Nothing else opens the menu, except that players with `customplugin.contracts.admin` (op) can type `/contracts` themselves to test it.

`/contractadmin <info|reroll|complete> <player> [number]` (`customplugin.contracts.admin`) is for testing: look at someone's
contracts, deal a fresh set, or finish one.

## The contracts

| id             | What counts                                                         | Default target | Default reward           |
|----------------|---------------------------------------------------------------------|----------------|--------------------------|
| `kill_player`  | Kill a player                                                       | 1              | random tier 1 weapon     |
| `deal_damage`  | Damage dealt to other players (arrows and abilities too)            | 1000           | random tier 2 weapon     |
| `take_damage`  | Damage taken, from anything                                         | 10000          | random tier 3 weapon     |
| `steps`        | Blocks walked, sprinted or crouched (from when it was dealt)        | 10000          | random tier 2 weapon     |
| `kill_streak`  | Kills in a row without dying (the streak carries over midnight)     | 3              | random tier 2 weapon     |
| `buy_tier_3`   | Buy a tier 3 weapon in /shop                                        | 1              | 32 kill tokens            |
| `buy_tier_2`   | Buy a tier 2 weapon                                                 | 1              | 16 kill tokens           |
| `buy_tier_1`   | Buy a tier 1 weapon                                                 | 1              | 8 kill tokens           |
| `pop_totems`   | Your own totems that popped                                         | 100            | Soul Totem               |
| `break_blocks` | Blocks broken (survival)                                            | 1000           | Moler Miner              |
| `fish`         | Fish caught                                                         | 100            | Ender Rod                |
| `turtle_armor` | Wear the full Turtle Shell set                                      | 1              | Turtle Chestplate        |
| `bow_shots`    | Arrows shot from a bow (not a crossbow)                             | 100            | Hunter's Bow             |
| `break_shields`| An axe hit that puts a blocking player's shield on cooldown         | 100            | Skull Bash               |

Damage is in half hearts (2 = 1 heart). In `contracts.yml`, `contracts.list.<id>` takes `enabled`, `target` and `reward`; a reward is
`tier:<n>`, `tokens:<n>` or `weapon:<id>`. A random weapon is picked from the weapon shop's weapons of that tier (never armor),
skipping ones the player already carries when duplicates are off.

Progress is saved in `plugins/CustomPlugin/contracts.yml` (every 30 seconds, on quit, on claim and on shutdown). Code:
`feature/contracts/` (`ContractManager` holds the rules, `ContractListener` does the counting, `ContractMenu` is the chest).
