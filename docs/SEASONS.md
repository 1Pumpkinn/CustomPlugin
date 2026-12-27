# Season reset: keeping limited weapons

The plugin keeps every player's limited weapons (anything whose `limited()` is true: the Santa set, Gingerbread Shield,
Peppermint Cutlass, Krampus Fork, Snow Bow, Christmas Tree Mace and the Collar) on a list in
`plugins/CustomPlugin/season-carryover.yml`.

## What counts

Players are only read when you run `/season save`: inventory, armor, offhand, ender chest, and anything inside a
shulker box or bundle they carry. Online players are read live, offline players from `world/playerdata/<uuid>.dat`.
A weapon in a normal chest or on the ground does not count.

A save **replaces** each player's list with what it finds: a weapon they died with and nobody recovered drops off.
A weapon in a team vault stays counted for one member (who had it, otherwise the owner). Don't run a save after a
wipe: empty players would get an empty list. Weapons added with `/season addweapon` are kept either way.

Team vaults are not cleared by a player data wipe, so `/season new` doesn't hand out copies that are still in them.

## Season 1 rank

Opening advent day 25 also gives the LuckPerms group `season1`. Owners are marked `og: true` in `season-carryover.yml`, and
each gets the group again the first time they are online in a new season, even if the LuckPerms data was wiped too.

## Doing the reset

1. Run `/season save`, wait for "Done", and check it with `/season view [player]`.
2. Stop the server, wipe the worlds and the player data, and leave `plugins/CustomPlugin/` alone.
3. Start the server and run `/season new 2`. Each player's limited weapons are put in a purple shulker box named
   "Season 1 limiteds" in their ender chest. Online players get theirs right away, everyone else when they join. If an
   ender chest is full the shulker box is given to the player directly.

The weapons that come back are fresh copies (upgrades or damage on the old item are not copied), and the count carries
over too: a player with 5 Peppermint Cutlasses gets 5 back. Stacks, shulker boxes and bundles are counted by what is
inside them.

A player gets their weapons back once per season, and only if they are not already carrying that weapon. Players who have
not rejoined since the season started are left as they were. The list keeps carrying over into season 3 and later.

## Commands (`customplugin.season.admin`, ops by default)

- `/season info` shows the season, how many players are on the list and how many are still waiting.
- `/season save` reads every player (online and offline) and adds what they have to the list.
- `/season view [player]` shows one player's list with how many of each (`peppermintcutlass x5`), or the total copies and players for each weapon.
- `/season addweapon <player> <weapon> [amount]` / `/season removeweapon <player> <weapon> [amount]` fix the list by hand (remove with no amount takes them all off). Added weapons are kept apart
  from save results.
- `/season new <number>` starts the new season.

## Which weapons are carried

Every weapon that returns `limited() == true`. To carry another weapon (for example a normal one that was an advent reward),
make it `limited()`. A limited weapon marked `notCarriedOver()` (the fishing-only Harpoon) is left behind. `/season addweapon` only accepts limited weapons too.
