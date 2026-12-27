# Season reset: keeping limited weapons

The plugin keeps every player's limited weapons (anything whose `limited()` is true: the Santa set, Gingerbread Shield,
Peppermint Cutlass, Krampus Fork, Snow Bow, Christmas Tree Mace and the Collar) on a list in
`plugins/CustomPlugin/season-carryover.yml`.

## What counts

The list always matches what a player was last seen carrying: inventory, armor, offhand, ender chest, and anything inside
a shulker box or bundle they carry.

- A player who dies with a limited weapon and never gets it back loses it from the list, so they don't get a new one.
- A player who picks up someone else's limited weapon (for example from a death drop) has it on their list, so it carries over for them.
- A weapon kept in a normal chest or on the ground does not count. Players should keep limiteds on them or in their ender chest before the reset.

Online players (admins, during maintenance) are checked live when they join or leave, when they open an advent door, and on `/season snapshot`.
`/season snapshot` also reads the saved player file (`world/playerdata/<uuid>.dat`) of every player who is offline, so
the whole server is covered, not only the people online.

## Season 1 rank

Opening advent day 25 also gives the LuckPerms group `season1`. Owners are marked `og: true` in `season-carryover.yml`, and
each gets the group again the first time they are online in a new season, even if the LuckPerms data was wiped too.

## Doing the reset

1. Run `/season end`. It locks the list, then reads everyone: online players live, everyone else from their player file.
   Wait for the "Done" message and check it with `/season status` and `/season list [player]`.
2. Stop the server, wipe the worlds and the player data, and leave `plugins/CustomPlugin/` alone.
3. Start the server and run `/season start 2`. The old list is backed up as `season-carryover-season1-backup.yml` and the
   list is unlocked. Each player's limited weapons are put in a purple shulker box named "Season 1 limiteds" (a second box
   if they have more than 27) in their ender chest, because their player data is gone. Admins who are online get theirs
   right away, everyone else gets theirs the first time they join (a couple of seconds after joining). If an ender chest
   is full the shulker box is given to the player directly.

The weapons that come back are fresh copies (upgrades or damage on the old item are not copied), and the count carries
over too: a player with 5 Peppermint Cutlasses gets 5 back. Stacks, shulker boxes and bundles are counted by what is
inside them.

While the list is locked nothing changes it, so players joining after the wipe (before `/season start`) can't overwrite
it with an empty inventory. `/season start` refuses to run unless the list is locked. If you run `/season end` and
change your mind, `/season unlock` puts things back to normal.

A player gets their weapons back once per season, and only if they are not already carrying that weapon. Players who have
not rejoined since the season started are left as they were. The list keeps carrying over into season 3 and later.

## Commands (`customplugin.season.admin`, ops by default)

- `/season status` shows the season, whether the list is locked, how many players are on the list and how many are still waiting.
- `/season snapshot` reads every player (online and offline) without locking.
- `/season end` locks the list and reads every player. Run it right before the wipe.
- `/season unlock` unlocks the list without starting a new season.
- `/season list [player]` shows one player's list with how many of each (`peppermintcutlass x5`), or the total copies and players for each weapon.
- `/season add <player> <weapon> [amount]` / `/season remove <player> <weapon> [amount]` fix the list by hand (remove with no amount takes them all off). Added weapons are kept apart
  from what players are seen carrying, so they are not dropped by the next check.
- `/season start <number>` starts the new season.

## Which weapons are carried

Every weapon that returns `limited() == true`. To carry another weapon (for example a normal one that was an advent reward),
make it `limited()`. A limited weapon marked `notCarriedOver()` (the fishing-only Harpoon) is left behind. `/season add` only accepts limited weapons too.
