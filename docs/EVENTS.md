# Server events

Two events run on their own timer or by hand: the **supply drop** and **capture the point**. All settings are under
`events:` in `config.yml` (`/customplugin reload` applies them; `/customplugin reset events confirm` puts the defaults back).

## Running them

| Command                                   | What it does                                                        |
|-------------------------------------------|---------------------------------------------------------------------|
| `/event list`                             | Shows what is running                                               |
| `/event supplydrop start [here\|x z]`     | Starts a drop at a random spot, where you stand, or at x z          |
| `/event capture start [here\|x z]`        | Same for the capture point                                          |
| `/event <supplydrop\|capture> stop`       | Ends it and removes everything it put in the world                  |
| `/event <supplydrop\|capture> status`     | One line about it                                                   |

Needs `customplugin.events.admin` (op by default). With `auto: true` an event starts by itself every `interval-minutes`
(plus or minus `jitter-minutes`) while at least `events.min-players` are online. The first automatic run is one interval after
the server starts. Only one of each runs at a time. Nothing is saved, a restart removes a running event.

Random spots are dry surface spots inside the circle `events.center-x / center-z / radius`, inside the world border, outside the
spawn zone and at least `min-spawn-distance` from the world spawn.

## Supply drop

A crate falls from `fall-height` blocks up, with a colored beam on the landing spot and the coordinates in chat. After it lands
a player right-clicks it and stays within 4 blocks for `open-seconds`. Taking damage or walking away stops the opening (anyone
can start again). When it opens the loot drops on the ground. An unopened crate vanishes after `despawn-minutes`.

Loot is `loot.rolls` weighted picks from `loot.entries`. An entry has a `type` and a `weight`:

| type          | extra keys           |
|---------------|----------------------|
| `kill-token`  | `min`, `max`         |
| `tier-weapon` | `tier`               |
| `weapon`      | `id` (a /weapon name) |
| `peppermint`  | `min`, `max`         |
| `item`        | `material`, `min`, `max` |

The crate is an item display with the `customplugin:supply_crate` model (`models/item/supply_crate.json`, texture
`textures/item/supply_crate.png`, converted from `supplycrate.bbmodel`). `scale` sets its size.

## Capture the point

A ring appears at a spot announced in chat. While exactly one player stands in it, the capture bar fills one second per second.
Two or more players inside = contested, nothing moves. Nobody inside, or another player standing on it alone, drains the bar. At
`capture-seconds` the holder wins `reward.kill-tokens` kill tokens and a random `reward.tier-weapon` weapon. With no winner the
event ends after `duration-minutes`. Players within 64 blocks see the bar. A player who dug down below the point's ground, or has blocks overhead, makes no progress and doesn't contest it.
