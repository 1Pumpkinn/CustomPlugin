# Advent calendar

The calendar is a 6 row chest with 24 doors. Day 1 opens on `advent.start-month` / `advent.start-day` (December 1st),
day 2 the next day, and so on (`advent.yml`). A door that has opened can be claimed any time later that
year. What a player has opened is saved in `plugins/CustomPlugin/advent-claims.yml` (and on the player), one number per year, written as soon as a door is opened and again on shutdown, so a restart keeps it and a new year starts a new calendar.

## Opening it: the gingerbread house NPC

Players open the calendar by right-clicking the gingerbread house NPC. `/advent` can't be typed in chat (same as
`/shop`); the NPC, or the console with `/advent <player>`, runs it. The NPC is built from entities (an item display with the
`customplugin:ginger` model, a floating label and an invisible click box), so no NPC plugin is needed, and it is saved with the
chunk.

- `/adventnpc spawn` places it where you stand, facing you. `/adventnpc remove` removes the one within 6 blocks.
- `advent.npc.scale`, `advent.npc.height-scale`, `advent.npc.label` and `advent.npc.label-gap` in `advent.yml` set its size, extra height, floating name and how far the name floats above it (remove and place it again to apply).
- Model: `models/item/ginger.json`, texture `textures/item/ginger.png`, item definition `items/ginger.json`.

`/adventnpc reset <player> [day]` (`customplugin.advent.admin`) closes doors again, and `advent.unlock-all: true` opens every
door that has a reward, both for testing.

## Adding a day

One line in `AdventRewards.register` (`feature/events/advent/AdventRewards.java`), next to the others:

```java
advent.addReward(5, "Frost Spear", () -> weaponRegistry.create("frostspear"));
advent.addReward(6, "4 Peppermint Candy", () -> peppermintCandy.create(4));
```

The label is only used in the chat message. The supplier makes a fresh item each time. A day with no line shows a closed
door that says it is empty. A reward that does not fit in the inventory is not given and the door stays closed.

## The background

The chest is the vanilla chest GUI with a picture drawn over it. The picture is one character of a resource pack font
(`font/advent_calendar.json`), and the menu title is that character, so there is no model involved and the picture can
be any size you like up to the chest. Nothing in the plugin needs to change when you swap the picture.

File: `src/main/resources/customplugin/assets/customplugin/textures/gui/advent_calendar.png`

- 256x256 PNG. Draw the calendar in the top-left 176x222 pixels (that is the whole chest including the player inventory
  below it) and leave the rest transparent.
- Make the 176x222 area fully opaque. Anything transparent shows the vanilla grey chest behind it.
- Items are drawn on top of the picture, so it only has to hold the artwork.
- Until the file exists the title shows a missing-character box.

Where the slots are, in pixels from the top-left corner of the 176x222 area (each slot is 16x16, the cell around it 18x18):

| What                    | Slot (column, row)                      | x of the 16x16 slot       | y                       |
|-------------------------|-----------------------------------------|---------------------------|-------------------------|
| Doors, left side        | columns 1, 2, 3, rows 1 to 4            | 26, 44, 62                | 36, 54, 72, 90          |
| Doors, right side       | columns 5, 6, 7, rows 1 to 4            | 98, 116, 134              | 36, 54, 72, 90          |
| Middle column (free)    | column 4, rows 1 to 4                   | 80                        | 36 to 106 (a tree, a star) |
| Info star               | column 4, row 0                         | 80                        | 18                      |
| Player inventory        | 3 rows of 9, then the hotbar            | 8, 26, 44 ... 152         | 140, 158, 176, hotbar 198 |

Day 1 is the top-left door and the days run left to right, then down: day 1 to 3 and 4 to 6 on the first row, 7 to 9 and
10 to 12 on the second, and so on to day 24 at the bottom right. The vanilla "Inventory" label is drawn in dark grey at
x 8, y 128, so keep that spot plain.

## The door items

Closed doors (not their day yet, or missed) are plain paper, and today's door is plain paper with a glint. They show the
day number in the corner of the slot (the stack size). Clicking a door that can't be claimed just plays a sound. To give
the doors your own art, add item definitions `items/advent_door_ready.json` / `items/advent_door_closed.json` and set the
item model back in `AdventMenu`; a model looks like:

```json
{
  "parent": "minecraft:item/generated",
  "textures": {
    "layer0": "customplugin:item/advent_door_ready"
  }
}
```

in `models/item/advent_door_ready.json`, with the PNG at `textures/item/advent_door_ready.png`. If the doors are already
drawn in the background, make the closed one fully transparent: the slot still has its tooltip and click, and the art
shows through. A door that has opened shows the reward item itself.

## Peppermint Candy

`PeppermintCandy` is a cookie with its own model (`peppermint_candy`), eatable at any hunger level. Eating it gives
Resistance II for 2 minutes. Its texture is `textures/item/peppermint_candy.png`. It is the day 2 reward (the Axe Blade moved to day 3). Ability damage is true damage and
ignores Resistance, so the candy only helps against normal hits.
