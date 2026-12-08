# Server events

Three events run on their own timer or by hand: the **supply drop**, **capture the point** and the **kill token rain**. All settings are under
`events:` in `events.yml` (`/customplugin reload` applies them; `/customplugin reset events confirm` puts the defaults back).

## Running them

| Command                                   | What it does                                                        |
|-------------------------------------------|---------------------------------------------------------------------|
| `/event list`                             | Shows what is running                                               |
| `/event supplydrop start [low\|mid\|high] [here\|x z]` | Starts a drop (tier optional, random if left out) at a random spot, where you stand, or at x z |
| `/event capture start [here\|x z]`        | Same for the capture point (each use adds one more, up to `max-active`) |
| `/event <supplydrop\|capture\|killtokenrain> stop` | Ends it and removes everything it put in the world                  |
| `/event <supplydrop\|capture> status`     | One line about it                                                   |

Needs `customplugin.events.admin` (op by default). Events are off by default; with `auto: true` an event starts by itself every `interval-minutes`
(plus or minus `jitter-minutes`) while at least `events.min-players` are online. The first automatic run is one interval after
the server starts. Only one of each runs at a time. Nothing is saved, a restart removes a running event.

Random spots are dry surface spots inside the circle `events.center-x / center-z / radius`, inside the world border, outside the
spawn zone and at least `min-spawn-distance` from the world spawn.

## Supply drop

A crate falls from `fall-height` blocks up, with a beam in its tier's color on the landing spot and the coordinates in chat.
Once it lands, players click it (left or right click, spamming is the point). Every click is a hit, everybody's hits add up
and whoever lands the last one breaks it open. The loot drops on the ground. An unopened crate vanishes after `despawn-minutes` (30), even if nobody was ever near it.

Every automatic drop is one of the `tiers`, picked by `weight` (high is much rarer, mid a bit rare). With `/event supplydrop start <tier>` you choose it. The crate's chunk is kept loaded while it exists, so it still lands when nobody is near. `hits` is how many clicks it takes:

| tier | weight | hits | loot                                   |
|------|--------|------|----------------------------------------|
| high | 5      | 1000 | 2 tier 1, 3 tier 2 and 6 tier 3 weapons |
| mid  | 25     | 750  | 1 tier 1, 2 tier 2 and 3 tier 3 weapons |
| low  | 70     | 500  | 1 tier 2 and 2 tier 3 weapons           |

`loot` is a list of entries, each with a `type` and a `count`:

| type          | extra keys               |
|---------------|--------------------------|
| `tier-weapon` | `tier` (different weapons while the tier has enough) |
| `weapon`      | `id` (a /weapon name)    |
| `kill-token`  | `min`, `max`             |
| `item`        | `material`, `min`, `max` |

Breaking the crate open plays the zombie breaking a door sound. The crate is an item display with the
`customplugin:supply_crate` model (`models/item/supply_crate.json`, texture `textures/item/supply_crate.png`, converted from
`supplycrate.bbmodel`). `scale` sets its size.

## Capture the point

`points-per-event` rings appear together, each at a random spot within `max-spawn-distance` blocks of the world spawn (at
least `min-point-distance` apart), each with its own prize (a random `reward.tier-weapon` weapon) floating above it.
`/event capture start` adds one more until `max-active` are up; `stop` removes all. Every second a player spends alone in a
ring adds one second to their own time and nothing drains. Players wearing no armor (`min-armor-pieces`) are ignored, and with
two or more armored players in the same ring it is contested (red) and paused for everyone. The first player to reach `capture-seconds` (300 = 5 minutes) wins the weapon, into
their inventory or, if it is full, their crafting grid (then the floor). `reward.kill-tokens` can add tokens on top. With no
winner the event ends after `duration-minutes`. Players within 64 blocks see the bar, which shows who leads.

The ring follows the ground, so it has a lowest and a highest particle. Only a player whose feet are between those two (a
little headroom included) counts, and a player with blocks overhead doesn't either. While the point is up nobody (except
creative players) can break, place or pour blocks inside the circle, so nobody can dig down into it or build up over it.

## Kill Token Rain

For `duration-minutes` (5) every player kill drops `kill-tokens` (2) kill tokens instead of 1, and kill tokens fall from the
sky like rain around the spawn zone (the WorldGuard region from `combat.spawn-zone.region`, not the world spawn; the world
spawn is used only if the world has no spawn zone): every `drop-every-ticks` (10, so 2 a second) `tokens-per-drop` (1) token
falls at a random spot within `radius` (100) blocks of the middle of the zone, from `height` (25) blocks up. It does not
rain on players and never inside the zone or within `region-margin` (3) blocks of it, so nobody can sit in spawn and
collect tokens. A token nobody picks up vanishes after `token-lifetime-seconds` (60). Spots in unloaded chunks are skipped.
A red boss bar shows the time left. `/event killtokenrain start` runs it (it ignores `here` and coordinates), `stop` ends it.

Always, rain or not: a player wearing no armor at all (no helmet, chestplate, leggings or boots) drops no kill tokens when
they are killed.
