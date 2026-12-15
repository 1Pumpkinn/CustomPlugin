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

## Setting one up

1. `/crate create bronze`
2. `/crate setname bronze <name>` and `/crate setkeyname bronze <name>`
3. Hold a reward and run `/crate addreward bronze <weight>` (a bigger weight is more likely; the item keeps its name,
   enchants and custom weapon data). Check chances with `/crate info bronze`.
4. Look at a block and run `/crate set bronze`. The block can't be broken, blown up or pushed; `/crate unset` frees it.
5. `/crate give <player> bronze [amount]` or `/crate giveall bronze [amount]` hands out keys.

Other commands: `delete`, `list`, `info`, `removereward <id> <number>`, `setweight <id> <number> <weight>`,
`preview <id>`, `reload` (re-reads crates.yml).

## Settings (`crates` in config.yml)

- `spin-steps`: how long the spin lasts (10 - 80).
- `broadcast-below-percent`: a win with a chance below this is announced to the server (0 = never).

Permission `customplugin.crate.use` (everyone by default) lets players open crates and look at the rewards.
The prize is picked when the spin starts, so closing the screen early, quitting or a restart hands it over at once.
