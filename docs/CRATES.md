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

Each crate picks how its opening looks with `/crate setanimation <id> <animation>`; `/crate animations` lists them.

| Animation | Looks like |
| --- | --- |
| `roulette` (default) | a row of rewards scrolls sideways and stops under the pointer |
| `compact` | one slot flicks through rewards inside a color-changing frame |
| `wheel` | an enchant glint circles a ring of rewards and lands on the prize |

More can be added in code: write a `CrateAnimation` and register it in `CrateAnimations`.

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

## Settings (`crates` in config.yml)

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
least `crates.broadcast-from-rarity` (config.yml, `none` turns the rarity check off). Guaranteed rewards are never
announced.

## Claim menu

A prize that does not fit in the player's inventory is no longer dropped on the floor. It is kept (crate-claims.yml,
saved straight away) and the player is told to use `/claim` (alias `/crateclaim`, permission `customplugin.crate.use`,
on by default). The menu lists everything waiting; click an item to take it or use Claim all. What still does not fit
stays in the menu. Keys given with `/crate give`, `/crate giveall` or returned when a spin can't start go there too,
and players with something waiting are reminded when they join.
