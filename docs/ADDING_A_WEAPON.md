# Adding a weapon

A weapon is two small classes plus its resource pack files. Everything else (the `/weapon` command, the shop,
the weapon limit, the dropped-item beacon, lore refreshing, the `weapons.<id>` entry in `weapons.yml`) is wired up
for you by `WeaponManager.register`.

Every weapon in the plugin is built this way. The Hunter's Bow (`weapon/huntersbow/HuntersBow.java` +
`weapon/huntersbow/HuntersBowListener.java`) is the smallest example; the Petal Blade (an effect owned by
the weapon) and the Zeus Disc (data components, a listener that needs shutting down) show the hooks below.

## Where things live

Everything for one weapon sits in its own package, named after the weapon: `weapon/<weaponname>/` holds the item,
its listener(s) and the effects it owns (`weapon/zeusdisc`, `weapon/huntersbow`, ...). A new
weapon gets a new folder under `weapon/`. Code shared by several weapons lives in a folder of its own
(`weapon/disc` has the flight code the Zeus Disc, Magnetic Disc and Hat share; plugin-wide listeners that do not
belong to one weapon — the fishing and egap listeners, the lore refresher — live in `listener/`).

Gameplay modules (bounties, contracts, crates, events, fishing, kill effects, leaderboard, weapon points, shops,
spawn zone, teams, warps, settings, chat, combat, seasons and ranks) each sit in their own package under `feature/`.

| Package                | What is in it                                                                      |
|------------------------|------------------------------------------------------------------------------------|
| `api`                  | The weapon framework: `CustomWeapon`, `AbilityListener`, `WeaponManager`, ...      |
| `api/damage`           | `TrueDamage`, `ShieldBlocking`, `DeathMessages`                                    |
| `api/target`           | `Targets`, `Aim`                                                                   |
| `api/cooldown`         | `CooldownBars`                                                                     |
| `api/enchant`          | `MaxEnchants`                                                                      |
| `api/glow`             | `GlowTeams`                                                                        |
| `api/registry`         | `Customs`, `WeaponRegistry`, `WeaponSettings`, `DisabledWeapons`              |
| `weapon`               | One package per weapon (`weapon/<weaponname>/`) plus shared code (`weapon/disc`)   |
| `command`              | `/weapon`, `/enchant`, `/customplugin reload`, ...                                  |
| `listener`             | Plugin-wide listeners: lore refresh, dropped-item glow, fishing, egap, death       |
| `feature/limit`        | Weapon points and the weapon limit (`WeaponLimit`, its menu, `/weaponpoints`)      |
| `feature/combat`       | Combat tag, `/combattag`, container lock                                          |
| `feature/spawn`        | Spawn zone, `/spawnzone`, `AbilityZone` (abilities off at spawn)                   |
| `feature/shop`         | The shop menu and the Shopkeepers hook                                             |
| `pack`                 | The bundled resource pack and its server                                           |

## 1. The item: extend `CustomWeapon`

```java
public final class MyBow extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x55FF55);

    public MyBow(JavaPlugin plugin) {
        //     plugin  /weapon id  model + tag name  display name  color  base item
        super(plugin, "mybow",     "my_bow",         "My Bow",     COLOR, Material.BOW);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.offhand("Does a thing"), Ability.passive("Does another thing"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new MyBowListener(context, this);
    }
}
```

| Member                         | What it does                                                                  |
|--------------------------------|-------------------------------------------------------------------------------|
| `abilities()`                  | The lore lines. `Ability.offhand / passive / use / of(trigger, text)`.        |
| `createListener(ctx)`          | Your abilities. Return `null` if the weapon has none.                         |
| `.tier(n)` / `.price(n)` / `.points(n)` (set where the weapon is registered) | The weapon's defaults live in code, not in the jar's `weapons.yml`. They are copied into the server's `weapons.yml` wherever it has no value (defaults: tier 2, price 32, points -1 = what the tier costs), and the server owner edits them there afterwards; their value always wins. |
| `meleeDamage()` / `attackSpeed()` | The weapon's hit and swing speed, replacing whatever the base item had (a netherite axe is 10 damage, a sword 1.6 attacks/s). Leave both out to keep the base item's. `applyMelee(meta, damage, speed)` does the same on a meta you build yourself. |
| `customizeMeta(ItemMeta)`      | Attributes, flags, unbreakable, etc.                                          |
| `finishItem(ItemStack)`        | Runs on the finished item, for what the meta can't reach (data components such as `JUKEBOX_PLAYABLE`). |
| `mimickable()`                 | `false` if the Mimic Wand must not copy it (default: everything but armor). Return `false` for a weapon that is used up or keeps progress on the player. |
| `maxEnchanted()`               | `false` to skip the automatic max enchants.                                   |
| `skippedEnchants()`            | Enchantment keys the automatic max enchants leave off (e.g. `Set.of("fire_aspect")`). |
| `hasCooldown()`                | `false` if no ability has a cooldown, so the forge won't roll Reduced Time.    |
| `deathMessages()`              | Death messages for ability kills (`<victim>`, `<killer>`, `<weapon>`); empty = the generic one. Call `markDeath(victim, killer)` in your listener right before the killing blow. |
| `onDisable()`                  | Only for state not made in `createListener`; helpers made there end with `context.onDisable(helper::shutdown)`. |
| `isWeapon(ItemStack)`          | Is this stack your weapon? Null-safe.                                         |

The `id` is lower case with no spaces. It is the `/weapon` name and the key under `weapons:` in `weapons.yml`.

## 2. The abilities: extend `AbilityListener`

```java
public final class MyBowListener extends AbilityListener<MyBow> {

    private static final String PULSE_ID = "my_pulse";

    public MyBowListener(WeaponContext context, MyBow weapon) {
        super(context, weapon);
    }

    @Override // F with the weapon in hand; the swap is already cancelled
    protected void onOffhand(Player player, boolean sneaking) {
        if (onCooldown(player, PULSE_ID)) return;           // the boss bar already shows the time left
        // ... do the thing ...
        startCooldown(player, PULSE_ID, "My Pulse", 30_000);
    }

    @Override protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        // a swing with your weapon landed on a valid target
    }

    @Override protected void onPlayerQuit(Player player)  { /* remove this player from your maps */ }
    @Override protected void onPlayerDeath(Player player) { /* drop primed state */ }
}
```

The base class already handles: the offhand key, restoring cooldown boss bars on join, hiding them on quit.
`onPlayerJoin(player)` runs right after the bars are restored, for anything else a weapon shows on join.
`usesOffhand()` returns `false` if the weapon does not use F (so F is left alone).

Helpers: `key(name)` (a namespaced key for tagging arrows or entities), `onCooldown(player, id)`,
`startCooldown(...)`. `cooldowns` (primed bars: `prime / updatePrimed / unprime`), `plugin` and `weapon` are fields.

### Helpers in the API

Reach for these before writing the same thing again:

| Class              | What it does                                                                                    |
|--------------------|-------------------------------------------------------------------------------------------------|
| `PrimedAbility`    | "Press F to arm, the next hit/shot/throw spends it, then a cooldown": the armed set and the boss bar. Make one with `primedAbility(...)` in your listener's constructor and the base class cancels it on drop and death and forgets it on quit. `prime` / `spend`; `disarm` + `startCooldown` / `rearm` when the action can fail. |
| `RightClick`       | `isUse(event)` and `yieldsToBlock(event)` for right-click handlers (chests and doors keep working). |
| `HeldWeapon`       | Take the weapon out of a hand to throw it, and put it back if the throw fails.                  |
| `Aim` (api/target)     | `crosshairTarget`, `crosshairTargetOrNear` and `firstTarget`: who the player or an arrow is aiming at.        |
| `DiscFlights` (weapon/disc) | The discs in the air, one per player, for throw-and-return weapons.                         |
| `TrueDamage` (api/damage) | Ability damage that ignores armor, enchants and resistance (`TrueDamage.apply(target, hearts * 2, attacker)`). Normal weapon hits stay normal damage. |
| `Targets` (api/target) | `canTarget`, `canTargetPlayer` and `isGone`: who an ability may hit, and when to stop following an entity. |

Every `AbilityListener` gets its own view of the cooldowns: starting a cooldown or priming an ability through
`cooldowns`/`startCooldown`/`primedAbility` also records the weapon as the player's last used one
(`LastUsedWeapons`, which the Mimic Wand reads). Plain melee hits and bow shots do not count, only abilities.
Weapons need nothing extra for this, as long as their abilities go through the listener's `cooldowns`.

Hooks on `AbilityListener` besides `onOffhand`: `onPlayerJoin`, `onWeaponDropped`, `onPlayerDeath`, `onPlayerQuit`.

Melee hits: override `onMeleeHit(attacker, victim, event)`. The base class has already checked the swing, the main
hand, the weapon limit, the target and ability damage. Use `wields(player)` for the same main-hand check elsewhere.

Arrow hits: override `onArrowHit(shooter, victim, arrow, event)` and check your own tag on the arrow.

Thrown, returning weapons: extend `ThrownDiscListener` (weapon/disc) and implement `launch`.

Two-handed weapons: call `denyOffhandWhile(predicate)` in the constructor to block offhand use. To also show (or
hide) the offhand item, make an `OffhandCover` and `start` it; it protects its own placeholder.

### Effects the weapon owns

A weapon that has an effect class (`PetalEffect`, `HatEffects`, ...) creates it in `createListener`, hands it to
its listener, and ends it with `context.onDisable(effect::removeAll)` (see `PetalBlade`, `Hat`), so it
is a local variable and not a field. The plugin then has nothing
weapon-specific to start or stop. An effect that something other than the weapon also uses (the Frost Spear's
`FrostEffects` is shared with the stun listener) is created by the plugin and passed to the weapon's constructor.

## 3. Register it

One line in `WeaponCatalog.registerAll` (`weapon/WeaponCatalog.java`), next to the Hunter's Bow. Every weapon, with its
tier and price, is listed there and nowhere else:

```java
weapons.register(new MyBow(plugin).tier(3).price(16));
```

A limited weapon (only named rewards like the advent calendar, a `weapon:<id>` contract or /weapon hand it out; random
rewards and fishing never pick it) is tagged where it is registered, with `.limited()` or `.limited(false)`:

```java
weapons.register(new MyBow(plugin).limited());
```

The other tags work the same way and can be chained: `.tier(n)`, `.price(n)` and `.points(n)` (the defaults written to
`weapons.yml`; tier 2 and price 32 when not set), `.notInShop()` (given out by /weapon and rewards but not listed in
the shop), `.noNamedRewards()` (contracts and event loot cannot name it either) and `.armor()` (sold in the armor shop
instead of the weapon shop).

## 4. Resource pack files

Under `src/main/resources/customplugin/assets/customplugin/` (the model name is the `keyName` from step 1):

- `textures/item/my_bow.png` (and `my_bow_pulling_0/1/2.png` for a bow)
- `models/item/my_bow.json` (and `my_bow_pulling_0/1/2.json`)
- `items/my_bow.json`

For a bow, copy the six `hunters_bow*` files and rename them. For other items copy the matching existing weapon.
No Java change is needed: the pack archive picks up everything in that folder.

## 5. Changing a weapon later

Players keep the items they already have, so a change has to reach old copies too. Tier, points and price are not on
the item: they are read from `weapons.yml` every time, so the weapon limit and the shops follow a change (and
`/customplugin reload` applies it to everything at once). Lore, attribute modifiers (damage, attack speed), the
unbreakable flag, the resource pack model and the skipped enchantments are re-synced by `WeaponLoreRefresher`: when a
player joins, picks the weapon up or opens a chest, barrel, shulker box, ender chest or hopper, and for everything
online and loaded on `/customplugin reload`. For anything else a new copy gets (max enchants, data components set in
`finishItem`), raise `upgradeVersion()` and put the missing parts in `upgradeComponents`, and old copies get it once.
Behavior that lives in a listener reads the item in hand each time, so it already applies to every copy. A data
component (like the Axe Blade's cobweb mining rule) is set in `finishItem` and added to old copies with an upgrade version.

If you change a weapon's `.tier()`, `.price()` or `.points()` where it is registered, `WeaponDefaultsSync` moves a server's
value along with it, unless the server owner set a different value. There is nothing to change in the jar's
`weapons.yml`: it holds no per-weapon entries.

## 6. Check before you ship: the leak checklist

- Every `Map<UUID, ...>` / `Set<UUID>` you add is cleared in `onPlayerQuit` (and `onPlayerDeath` if it should not
  survive death).
- Every `BukkitRunnable` you start is cancelled when its target dies, leaves or the effect ends, and checks
  `Targets.isGone(entity)` / `player.isOnline()` each tick.
- Every `Display` entity you spawn is `setPersistent(false)` and removed when the plugin stops (`context.onDisable`), so a restart or reload
  leaves none behind.
- Anything keyed by an *entity* (an arrow, a trident) is tagged with persistent data instead of held in a map, or
  the map entry has a timeout.
- An item you take from a player is always handed back or dropped, even if the player quits meanwhile.
