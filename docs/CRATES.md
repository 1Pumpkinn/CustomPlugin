# Crates

Crates are made in game with `/crate` (permission `customplugin.crate.admin`, op by default) and saved in `crates.yml`.
A player right-clicks a crate block holding the crate's key and a row of rewards spins until the prize stops in the
middle. Left-click a crate block to see every reward and its chance.

## Color codes

Crate names and key names take `&` color codes, including hex colors, so a gradient is one hex code per letter:

```
/crate setname bronze &#CD7F32&lB&#C6792E&lr&#BF7329&lo&#B76E25&ln&#B06820&lz&#A9621C&le
```

| Code | Does |
| --- | --- |
| `&#RRGGBB` | hex color (`&x&R&R&G&G&B&B` also works) |
| `&0`-`&9`, `&a`-`&f` | the 16 vanilla colors |
| `&l` `&o` `&n` `&m` `&k` | bold, italic, underline, strikethrough, obfuscated |
| `&r` | reset |

A crate's key copies its name and colors: unless you set a key name with `setkeyname`, the key is named like the crate
(gradient included) plus ` Key` in the crate's first color, so the bronze crate above gives a gradient `Bronze Key`.
`/crate setkeyname <id> auto` goes back to that.

As in the game, a color code switches off the formatting before it, so put `&l` **after** the color (`&#CD7F32&lB`).
Italic is off unless you use `&o`. The same codes are used in `ColorText` if other features need colored text.

## The in-game editor

`/crate` (or `/crate editor [id]`) opens the editor, so no commands are needed to set a crate up:

- **Crate list**: click a crate to edit it, or the star to make one (you type the id in chat; `cancel` goes back).
- **Crate screen**: change the crate name, key name and hologram (typed in chat, color codes work), cycle the
  animation, get keys, make the block you look at open the crate (right-click frees it), preview, or delete it.
- **Rewards**: click an item in your own inventory (or drop the item you hold on the screen) to add it with weight 1;
  it keeps its name, enchants and custom data. On a reward, left/right-click changes the weight by 1, shift-click by
  10, middle-click lets you type an exact weight, F (swap hands) cycles its rarity and Q removes it. The chance in
  percent and the rarity are on every reward.
- **Guaranteed rewards**: click an item in your inventory, type the opening number (`10`, or `10 repeat` for every
  10th). Left/right-click changes the number, middle-click switches between once and every Nth, Q removes it.

Everything is saved as soon as you change it. The commands below still work and do the same things.

## Setting one up with commands

1. `/crate create bronze`
2. `/crate setname bronze <name>` and `/crate setkeyname bronze <name>`
3. Hold a reward and run `/crate addreward bronze <weight>` (a bigger weight is more likely; the item keeps its name,
   enchants and custom weapon data). Check chances with `/crate info bronze`.
4. Look at a block and run `/crate set bronze`. The block can't be broken, blown up or pushed; `/crate unset` frees it.
5. `/crate give <player> bronze [amount]` or `/crate giveall bronze [amount]` hands out keys.

Other commands: `delete`, `list`, `info`, `removereward <id> <number>`, `setweight <id> <number> <weight>`,
`setrarity <id> <number> <common|uncommon|rare|epic|legendary|auto>`,
`preview <id>`, `reload` (re-reads crates.yml).

Keys are always real items (tripwire hooks); there are no virtual keys.

## Opening animations

Each crate picks how its opening looks with `/crate setanimation <id> <animation>`; `/crate animations` lists them (or click the animation icon in the editor).
The first three play as items floating above the crate, seen only by the player opening it; the rest open a screen.

| Animation | Looks like |
| --- | --- |
| `ring` (default) | items turn in a wheel above the crate, the prize stops on top |
| `row` | a row of items scrolls above the crate and stops on the prize |
| `single` | one big item flicks through the rewards above the crate |
| `roulette` | a row of rewards scrolls sideways and stops under the pointer |
| `compact` | one slot flicks through rewards inside a color-changing frame |
| `wheel` | an enchant glint circles a ring of rewards and lands on the prize |

More can be added in code: write a `DisplayAnimation` or `GuiAnimation` and register it in `CrateAnimations`.

## Holograms and particles

Every crate block gets a hologram and a few drifting particles while players are nearby. Change the lines with
`/crate sethologram <id> <line 1 | line 2 | ...>`; `|` starts a new line, `{name}`, `{key}` and `{rewards}` are filled
in, color codes work. `/crate sethologram <id> off` removes it, `default` puts the original lines back.

## Guaranteed rewards

A crate can hand out a fixed prize on a player's Nth opening (a milestone, shown in the preview with the player's own
progress), instead of a random roll:

- `/crate addguarantee <id> 10` with the item in your hand: the 10th opening of that crate gives it, once.
- `/crate addguarantee <id> 10 repeat`: every 10th opening gives it.
- `/crate removeguarantee <id> <number>` (numbers are in `/crate info`).

The first matching guarantee in the list wins when two land on the same opening. A guaranteed prize is never announced
as a lucky pull. Openings are counted per player and crate in `crate-data.yml`; look at them with
`/crate opens <player> [id]` and clear them with `/crate resetopens <player> <id>`. A key that is given back because
the spin could not start does not count as an opening.

## Settings (`crates` in crate-settings.yml)

- `spin-steps`: how long the spin lasts (10 - 80).
- `broadcast-below-percent`: a win with a chance below this is announced to the server (0 = never).
- `hologram-height`: how far above the block the hologram floats.
- `idle-particle`: `end_rod`, `enchant`, `flame`, `happy_villager`, `portal`, `totem` or `none`.

Permission `customplugin.crate.use` (everyone by default) lets players open crates and look at the rewards.
The prize is picked when the spin starts, so closing the screen early, quitting or a restart hands it over at once.

## Rarities

Every reward has a rarity: common, uncommon, rare, epic or legendary. It is shown on the reward in the preview, in the
opening animation and in the win message. Set one with `/crate setrarity <id> <number> <rarity>` or press F on the
reward in the editor (it cycles auto, common, ... legendary, auto). A reward set to `auto` gets its rarity from its
chance: under 1% legendary, under 5% epic, under 15% rare, under 35% uncommon, otherwise common. Guaranteed rewards
always count as legendary.

A win is announced to the whole server when its chance is below `crates.broadcast-below-percent` or its rarity is at
least `crates.broadcast-from-rarity` (crate-settings.yml, `none` turns the rarity check off). Guaranteed rewards are never
announced.

## Claim menu

A prize that does not fit in the player's inventory is no longer dropped on the floor. It is kept (crate-claims.yml,
saved straight away) and the player is told to use `/claim` (alias `/crateclaim`, permission `customplugin.crate.use`,
on by default). The menu lists everything waiting; click an item to take it or use Claim all. What still does not fit
stays in the menu. Keys given with `/crate give`, `/crate giveall` or returned when a spin can't start go there too,
and players with something waiting are reminded when they join.

## Fishing loot

What fishing gives is a table in `fishing-loot.yml`, and it hands out crate keys, so it is edited with the crates:
`/fishLootable` (or the fishing rod in the crate list) opens it. Every catch becomes **one** entry, the heavier ones
more often. The default table:

| Catch | Chance |
| --- | --- |
| Cod | 20% |
| Salmon | 20% |
| Tropical fish | 20% |
| Pufferfish | 17% |
| Kill Tokens (1-8) | 5% |
| Nautilus shell | 10% |
| Bronze key | 5% |
| Silver key | 2.5% |
| Gold key | 0.5% |

The key entries point at the crates `bronze`, `silver` and `gold`; a key entry whose crate does not exist can't be
caught, and its chance goes to the other entries until the crate is made (`/fishLootable list` and the editor show which).
On top of the table, `fishing.weapon-chance-percent` (weapons.yml) is the separate chance of a random weapon.

In the editor: click an item in your inventory (or drop the one you hold on the screen) to add it. A crate key is saved
as "a key of that crate", a Kill Token as a Kill Token entry, anything else as the item itself with its name, enchants
and custom data. Left-click an entry to type its chance in %, right-click to type how many (`3` or a range like `1-8`),
Q removes it. Shift-click the TNT to put the default table back. `/fishLootable list` prints the table and
`/fishLootable reload` re-reads the file after hand edits. `fishing.loot-table: false` in weapons.yml turns the table
off and brings back vanilla loot.

## Custom key textures

Every key has `custom_model_data` with one string: the id of its crate (`bronze`, `silver`, `gold`...), next to the
tag that makes it a key. A resource pack can pick a texture from it, for example `assets/minecraft/items/tripwire_hook.json`
(optional; the bundled textures below don't need it):

```json
{
  "model": {
    "type": "minecraft:select",
    "property": "minecraft:custom_model_data",
    "cases": [
      { "when": "bronze", "model": { "type": "minecraft:model", "model": "customplugin:item/crate_key_bronze" } },
      { "when": "silver", "model": { "type": "minecraft:model", "model": "customplugin:item/crate_key_silver" } },
      { "when": "gold",   "model": { "type": "minecraft:model", "model": "customplugin:item/crate_key_gold" } }
    ],
    "fallback": { "type": "minecraft:model", "model": "minecraft:item/tripwire_hook" }
  }
}
```

Keys without a case (and everyone without the pack) still look like a tripwire hook.

The pack already has textures for the `bronze`, `silver` and `gold` keys (`textures/item/crate_key_<id>.png`, with
`models/item/crate_key_<id>.json` and `items/crate_key_<id>.json` next to them), and keys of the crates listed in
`crates.key-models` (crate-settings.yml) use them through the item model `customplugin:crate_key_<crate id>`. For another
crate, add those three files for it and put its id in `crates.key-models`. Keys made before this change have no model
data; they still open crates, and are replaced by new ones as they are given out.
