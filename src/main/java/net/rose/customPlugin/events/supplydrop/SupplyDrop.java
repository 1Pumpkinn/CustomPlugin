package net.rose.customPlugin.events.supplydrop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.rose.customPlugin.events.EventLocations;
import net.rose.customPlugin.events.ServerEvent;
import net.rose.customPlugin.events.advent.PeppermintCandy;
import net.rose.customPlugin.util.WeaponRewards;
import net.rose.customPlugin.weapon.killtoken.KillToken;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * The supply drop: a crate (an item display wearing the {@code customplugin:supply_crate} model) falls from the sky to
 * a spot announced in chat, with a colored beam on the landing spot so it can be found. Once it lands, a player
 * right-clicks it and stays close for {@code open-seconds}: taking damage or walking away stops the opening, so it is a
 * fight. When it opens, the loot drops on the ground for anyone to take. An unopened crate vanishes after
 * {@code despawn-minutes}.
 *
 * <p>Everything is read from {@code events.supply-drop} in config.yml. Nothing is saved: a restart removes the crate.
 */
public final class SupplyDrop implements ServerEvent, Listener {

    private static final String PATH = "events.supply-drop.";
    private static final double OPEN_RANGE = 4.0;

    private final JavaPlugin plugin;
    private final EventLocations locations;
    private final WeaponRewards rewards;
    private final KillToken killToken;
    private final PeppermintCandy candy;
    private final NamespacedKey tag;
    private final ItemStack crateItem;

    private Crate crate;
    private boolean starting;

    /** Everything one crate is made of. */
    private static final class Crate {
        private final World world;
        private final Location ground;
        private final double scale;
        private ItemDisplay display;
        private Interaction box;
        private TextDisplay label;
        private BukkitTask fall;
        private BukkitTask beam;
        private BukkitTask despawn;
        private BukkitTask opening;
        private UUID opener;
        private boolean landed;

        private Crate(World world, Location ground, double scale) {
            this.world = world;
            this.ground = ground;
            this.scale = scale;
        }

        private List<Entity> parts() {
            List<Entity> parts = new ArrayList<>();
            if (display != null) parts.add(display);
            if (box != null) parts.add(box);
            if (label != null) parts.add(label);
            return parts;
        }
    }

    public SupplyDrop(JavaPlugin plugin, EventLocations locations, WeaponRewards rewards, KillToken killToken,
                      PeppermintCandy candy) {
        this.plugin = plugin;
        this.locations = locations;
        this.rewards = rewards;
        this.killToken = killToken;
        this.candy = candy;
        this.tag = new NamespacedKey(plugin, "supply_crate");

        // The crate model from the resource pack (customplugin:item/supply_crate); the base item is never seen.
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "supply_crate"));
        stack.setItemMeta(meta);
        this.crateItem = stack;
    }

    @Override
    public String id() {
        return "supplydrop";
    }

    @Override
    public String displayName() {
        return "Supply Drop";
    }

    @Override
    public String configKey() {
        return "supply-drop";
    }

    @Override
    public boolean isActive() {
        return crate != null || starting;
    }

    @Override
    public String status() {
        if (crate == null) return starting ? "finding a spot" : "not running";
        Location at = crate.ground;
        return (crate.landed ? "landed at " : "falling to ") + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ();
    }

    @Override
    public void start(Location at, Consumer<String> reply) {
        if (isActive()) {
            reply.accept("A supply drop is already running (" + status() + ").");
            return;
        }
        if (at != null) {
            launch(at);
            reply.accept("Supply drop started at " + at.getBlockX() + ", " + at.getBlockZ() + ".");
            return;
        }
        starting = true;
        locations.pick(spot -> {
            starting = false;
            if (spot == null) {
                reply.accept("Could not find a good spot for the supply drop, try again.");
                return;
            }
            if (crate != null) {
                reply.accept("A supply drop is already running (" + status() + ").");
                return;
            }
            launch(spot);
            reply.accept("Supply drop started at " + spot.getBlockX() + ", " + spot.getBlockZ() + ".");
        });
    }

    @Override
    public void stop() {
        if (crate != null) clear(crate);
        starting = false;
    }

    // ------------------------------------------------------------------ Falling

    private void launch(Location ground) {
        World world = ground.getWorld();
        double scale = Math.max(0.2, plugin.getConfig().getDouble(PATH + "scale", 0.75));
        double fallHeight = Math.max(10, plugin.getConfig().getDouble(PATH + "fall-height", 100));
        double speed = Math.max(0.05, plugin.getConfig().getDouble(PATH + "fall-speed", 0.3));

        Crate made = new Crate(world, ground.clone(), scale);
        this.crate = made;

        double centerOffset = 0.5 * scale; // the model's middle is on the entity, so its bottom is half a block (x scale) lower
        double restY = ground.getY() + centerOffset;
        double startY = Math.min(restY + fallHeight, world.getMaxHeight() - 2);

        made.display = world.spawn(new Location(world, ground.getX(), startY, ground.getZ()), ItemDisplay.class, display -> {
            display.setItemStack(crateItem.clone());
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f((float) scale, (float) scale, (float) scale), new Quaternionf()));
            display.setViewRange(2f);
            display.setTeleportDuration(1);
            display.setPersistent(false);
            display.setInvulnerable(true);
            display.setGravity(false);
        });

        announce("A supply crate is falling" + where(ground) + "!");
        for (Player player : world.getPlayers()) {
            player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.6f);
        }

        made.beam = new BukkitRunnable() {
            @Override
            public void run() {
                if (crate != made) {
                    cancel();
                    return;
                }
                beam(made);
            }
        }.runTaskTimer(plugin, 0L, 10L);

        made.fall = new BukkitRunnable() {
            @Override
            public void run() {
                if (crate != made || made.display == null || !made.display.isValid()) {
                    cancel();
                    if (crate == made) clear(made);
                    return;
                }
                Location now = made.display.getLocation();
                double next = now.getY() - speed;
                world.spawnParticle(Particle.CLOUD, now, 3, 0.25, 0.1, 0.25, 0.01);
                if (next <= restY) {
                    made.display.teleport(new Location(world, ground.getX(), restY, ground.getZ()));
                    cancel();
                    land(made);
                    return;
                }
                made.display.teleport(new Location(world, ground.getX(), next, ground.getZ()));
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** A tall colored column on the landing spot, visible from far away. */
    private void beam(Crate made) {
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(0xFFAA00), 3f);
        for (double dy = 0; dy < 70; dy += 2) {
            made.world.spawnParticle(Particle.DUST, made.ground.getX(), made.ground.getY() + dy, made.ground.getZ(),
                    1, 0.1, 0, 0.1, 0, dust, true);
        }
    }

    private void land(Crate made) {
        made.landed = true;
        Location ground = made.ground;
        World world = made.world;
        double height = 1.95 * made.scale;

        world.playSound(ground, Sound.ENTITY_GENERIC_EXPLODE, 2f, 1.2f);
        world.playSound(ground, Sound.BLOCK_ANVIL_LAND, 2f, 0.6f);
        world.spawnParticle(Particle.POOF, ground, 40, 1.0, 0.3, 1.0, 0.05);
        world.spawnParticle(Particle.FIREWORK, ground.clone().add(0, 0.5, 0), 30, 0.8, 0.5, 0.8, 0.1);

        made.box = world.spawn(ground.clone(), Interaction.class, box -> {
            box.setInteractionWidth((float) (2.2 * made.scale));
            box.setInteractionHeight((float) height);
            box.setResponsive(true);
            box.setPersistent(false);
            box.setInvulnerable(true);
            box.setGravity(false);
            box.getPersistentDataContainer().set(tag, PersistentDataType.BYTE, (byte) 1);
        });
        made.label = world.spawn(ground.clone().add(0, height + 0.6, 0), TextDisplay.class, text -> {
            text.text(LegacyComponentSerializer.legacyAmpersand().deserialize("&6&lSupply Crate\n&7Right-click to open"));
            text.setBillboard(Display.Billboard.CENTER);
            text.setSeeThrough(false);
            text.setPersistent(false);
            text.setInvulnerable(true);
            text.setGravity(false);
        });

        announce("The supply crate has landed" + where(ground) + "! Right-click it and stay close to open it.");

        long despawnTicks = (long) (Math.max(1, plugin.getConfig().getDouble(PATH + "despawn-minutes", 10)) * 60 * 20);
        made.despawn = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (crate != made) return;
            announce("The supply crate was never opened and has vanished.");
            clear(made);
        }, despawnTicks);
    }

    // ------------------------------------------------------------------ Opening

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction box)
                || !box.getPersistentDataContainer().has(tag, PersistentDataType.BYTE)) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;

        Crate made = crate;
        if (made == null || !made.landed || !box.equals(made.box)) return;
        Player player = event.getPlayer();
        if (made.opener != null) {
            if (!made.opener.equals(player.getUniqueId())) {
                player.sendActionBar(Component.text("Someone is already opening the crate", NamedTextColor.RED));
            }
            return;
        }
        beginOpening(made, player);
    }

    private void beginOpening(Crate made, Player player) {
        int totalTicks = Math.max(1, plugin.getConfig().getInt(PATH + "open-seconds", 8)) * 20;
        made.opener = player.getUniqueId();
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 1f, 0.8f);

        made.opening = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (crate != made) {
                    cancel();
                    return;
                }
                if (!player.isOnline() || player.isDead() || !player.getWorld().equals(made.world)
                        || player.getLocation().distanceSquared(made.ground) > OPEN_RANGE * OPEN_RANGE) {
                    interrupt(made, player, "You moved too far from the crate");
                    return;
                }
                ticks += 2;
                if (ticks >= totalTicks) {
                    cancel();
                    open(made, player);
                    return;
                }
                player.sendActionBar(Component.text("Opening the crate  ", NamedTextColor.GOLD)
                        .append(bar((double) ticks / totalTicks)));
                if (ticks % 10 == 0) player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.2f);
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    private static Component bar(double fraction) {
        int filled = (int) Math.round(20 * Math.min(1.0, fraction));
        return Component.text("|".repeat(filled), NamedTextColor.GREEN)
                .append(Component.text("|".repeat(20 - filled), NamedTextColor.DARK_GRAY));
    }

    private void interrupt(Crate made, Player player, String why) {
        if (made.opening != null) made.opening.cancel();
        made.opening = null;
        made.opener = null;
        if (player.isOnline() && !why.isEmpty()) {
            player.sendActionBar(Component.text(why, NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.BLOCK_CHEST_CLOSE, 1f, 0.8f);
        }
    }

    /** Getting hurt while opening stops it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Crate made = crate;
        if (made == null || made.opener == null || !(event.getEntity() instanceof Player player)) return;
        if (player.getUniqueId().equals(made.opener)) interrupt(made, player, "You were hit, the opening stopped");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Crate made = crate;
        if (made != null && event.getPlayer().getUniqueId().equals(made.opener)) interrupt(made, event.getPlayer(), "");
    }

    private void open(Crate made, Player opener) {
        Location at = made.ground.clone().add(0, 0.5, 0);
        World world = made.world;
        world.playSound(at, Sound.BLOCK_CHEST_OPEN, 2f, 0.7f);
        world.playSound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 2f, 1f);
        world.spawnParticle(Particle.FIREWORK, at, 60, 0.8, 0.8, 0.8, 0.15);

        for (ItemStack item : rollLoot()) {
            if (item != null && !item.isEmpty()) world.dropItemNaturally(at, item);
        }
        announce(opener.getName() + " opened the supply crate" + where(made.ground) + ". The loot is on the ground!");
        clear(made);
    }

    // ------------------------------------------------------------------ Loot

    /**
     * Rolls {@code loot.rolls} times on the weighted {@code loot.entries} list. An entry is a map with a {@code type}
     * (kill-token, tier-weapon, weapon or item) and a {@code weight}, plus {@code min} / {@code max} for an
     * amount, {@code tier}, {@code id} (a weapon id) or {@code material}.
     */
    private List<ItemStack> rollLoot() {
        List<Map<?, ?>> entries = plugin.getConfig().getMapList(PATH + "loot.entries");
        int rolls = Math.max(1, plugin.getConfig().getInt(PATH + "loot.rolls", 3));
        List<ItemStack> loot = new ArrayList<>();

        int total = 0;
        for (Map<?, ?> entry : entries) total += Math.max(0, number(entry, "weight", 1));
        if (total <= 0) return loot;

        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < rolls; i++) {
            int pick = random.nextInt(total);
            for (Map<?, ?> entry : entries) {
                pick -= Math.max(0, number(entry, "weight", 1));
                if (pick < 0) {
                    ItemStack item = build(entry, random);
                    if (item != null) loot.add(item);
                    break;
                }
            }
        }
        return loot;
    }

    private ItemStack build(Map<?, ?> entry, ThreadLocalRandom random) {
        int min = Math.max(1, number(entry, "min", 1));
        int max = Math.max(min, number(entry, "max", min));
        int amount = random.nextInt(min, max + 1);
        Object type = entry.get("type");
        String kind = type == null ? "" : type.toString().toLowerCase(Locale.ROOT);

        switch (kind) {
            case "kill-token":
                return killToken.create(Math.min(amount, 64));
            case "tier-weapon":
                return rewards.randomWeapon(number(entry, "tier", 3), null);
            case "weapon": {
                Object id = entry.get("id");
                return id == null ? null : rewards.weapon(id.toString());
            }
            case "peppermint":
                return null; // Christmas items are advent calendar only: an old config entry is ignored
            case "item": {
                Object name = entry.get("material");
                Material material = name == null ? null : Material.matchMaterial(name.toString());
                if (material == null || material.isAir()) return null;
                return new ItemStack(material, Math.min(amount, material.getMaxStackSize()));
            }
            default:
                plugin.getLogger().warning("Unknown supply drop loot type '" + kind + "' in config.yml");
                return null;
        }
    }

    private static int number(Map<?, ?> entry, String key, int fallback) {
        Object value = entry.get(key);
        return value instanceof Number number ? number.intValue() : fallback;
    }

    // ------------------------------------------------------------------ Misc

    private String where(Location at) {
        if (!plugin.getConfig().getBoolean(PATH + "announce-coordinates", true)) return "";
        return " at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ();
    }

    private void announce(String message) {
        plugin.getServer().broadcast(Component.text("[Supply Drop] ", NamedTextColor.GOLD)
                .append(Component.text(message, NamedTextColor.YELLOW)));
    }

    /** Removes the crate and everything that belongs to it. */
    private void clear(Crate made) {
        for (BukkitTask task : new BukkitTask[]{made.fall, made.beam, made.despawn, made.opening}) {
            if (task != null) task.cancel();
        }
        for (Entity part : made.parts()) part.remove();
        if (crate == made) crate = null;
    }
}
