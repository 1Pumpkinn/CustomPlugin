package net.rose.customPlugin.events.supplydrop;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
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
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.World;
import org.bukkit.util.VoxelShape;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * The supply drop: a crate (an item display wearing the {@code customplugin:supply_crate} model) falls from the sky to
 * a spot announced in chat, with a colored beam on the landing spot so it can be found. Crates come in tiers (see
 * {@code events.supply-drop.tiers}): one is picked by weight each time, and the higher the tier the more hits the crate
 * takes. Once it lands, players click it (left or right click, as fast as they like) and every click is a hit. The hits
 * of everybody add up, and whoever lands the last one breaks it open: the loot drops on the ground for anyone to take.
 * An unopened crate vanishes after {@code despawn-minutes} (30), even if nobody was ever near it: its chunk is kept loaded.
 * The crate descends for {@code fall-seconds} (60), rests on the highest ground under its whole footprint (so it never
 * sinks into a slope or a ledge), lands early on any block that is in its way (so building up to it gains nothing: it
 * stops on the pillar), and the loot is scattered up to {@code scatter-radius} (10) blocks around it.
 * Several crates can be dropped at once by hand with /event supplydrop start (the automatic timer only starts a new
 * drop while none is running).
 *
 * <p>Everything is read from {@code events.supply-drop} in config.yml. Nothing is saved: a restart removes the crate.
 */
public final class SupplyDrop implements ServerEvent, Listener {

    private static final String PATH = "events.supply-drop.";

    private final JavaPlugin plugin;
    private final EventLocations locations;
    private final WeaponRewards rewards;
    private final KillToken killToken;
    private final PeppermintCandy candy;
    private final NamespacedKey tag;
    private final ItemStack crateItem;
    /** The server tick each player last hit the crate on, so one click that arrives as two events counts once. */
    private final Map<UUID, Integer> lastHit = new HashMap<>();

    /** Every crate that is falling or waiting to be opened (more than one when dropped by hand). */
    private final List<Crate> crates = new ArrayList<>();
    /** How many drops are still looking for a spot. */
    private int starting;

    /** One kind of crate, read from {@code events.supply-drop.tiers.<key>}. */
    private record Tier(String key, String name, TextColor color, int weight, int hits, List<Map<?, ?>> loot) {
    }

    /** Everything one crate is made of. */
    private static final class Crate {
        private final World world;
        private final Location ground;
        private final double scale;
        private final Tier tier;
        private ItemDisplay display;
        private Interaction box;
        private TextDisplay label;
        private BukkitTask fall;
        private BukkitTask beam;
        private BukkitTask despawn;
        private int hits;
        private boolean landed;
        /** The chunk the crate is in is kept loaded, or it vanishes when nobody is near (see launch). */
        private boolean ticket;

        private Crate(World world, Location ground, double scale, Tier tier) {
            this.world = world;
            this.ground = ground;
            this.scale = scale;
            this.tier = tier;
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
        return !crates.isEmpty() || starting > 0;
    }

    @Override
    public String status() {
        if (crates.isEmpty()) return starting > 0 ? "finding a spot" : "not running";
        List<String> parts = new ArrayList<>();
        for (Crate made : crates) {
            Location at = made.ground;
            parts.add(made.tier.name() + " crate " + (made.landed
                    ? "landed at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ()
                    + " (" + made.hits + " / " + made.tier.hits() + " hits)"
                    : "falling to " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ()));
        }
        return String.join("; ", parts);
    }

    @Override
    public void start(Location at, Consumer<String> reply) {
        start(at, null, reply);
    }

    /** The ids of the tiers ({@code high}, {@code mid}...), for /event. */
    public List<String> tierKeys() {
        List<String> keys = new ArrayList<>();
        for (Tier tier : tiers()) keys.add(tier.key());
        return keys;
    }

    /**
     * Starts a drop of the given tier (the key from config.yml), or of a random tier by weight when {@code tierKey}
     * is null, which is what the automatic drops do.
     */
    public void start(Location at, String tierKey, Consumer<String> reply) {
        Tier chosen = null;
        if (tierKey != null) {
            for (Tier tier : tiers()) {
                if (tier.key().equalsIgnoreCase(tierKey)) chosen = tier;
            }
            if (chosen == null) {
                reply.accept("There is no crate tier called '" + tierKey + "' (" + String.join(", ", tierKeys()) + ").");
                return;
            }
        }
        final Tier forced = chosen;
        // Several drops can run at once: starting one while another is falling or waiting just adds a crate.
        if (at != null) {
            Location spot = settle(at);
            launch(spot, forced);
            reply.accept("Supply drop started at " + spot.getBlockX() + ", " + spot.getBlockZ() + ".");
            return;
        }
        starting++;
        locations.pick(found -> {
            starting = Math.max(0, starting - 1);
            if (found == null) {
                reply.accept("Could not find a good spot for the supply drop, try again.");
                return;
            }
            Location spot = settle(found);
            launch(spot, forced);
            reply.accept("Supply drop started at " + spot.getBlockX() + ", " + spot.getBlockZ() + ".");
        });
    }

    @Override
    public void stop() {
        for (Crate made : new ArrayList<>(crates)) clear(made);
        starting = 0;
    }

    // ------------------------------------------------------------------ Tiers

    /** The tiers in config.yml, in file order. */
    private List<Tier> tiers() {
        List<Tier> tiers = new ArrayList<>();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection(PATH + "tiers");
        if (section == null) return tiers;
        for (String key : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(key);
            if (entry == null) continue;
            tiers.add(new Tier(key, entry.getString("name", capitalize(key) + " Tier"), color(entry.getString("color")),
                    Math.max(0, entry.getInt("weight", 1)), Math.max(1, entry.getInt("hits", 500)),
                    entry.getMapList("loot")));
        }
        return tiers;
    }

    /** One tier picked by weight, or null if none can be picked. */
    private Tier pickTier() {
        List<Tier> tiers = tiers();
        int total = 0;
        for (Tier tier : tiers) total += tier.weight();
        if (total <= 0) return null;
        int pick = ThreadLocalRandom.current().nextInt(total);
        for (Tier tier : tiers) {
            pick -= tier.weight();
            if (pick < 0) return tier;
        }
        return null;
    }

    private static String capitalize(String key) {
        return key.isEmpty() ? key : key.substring(0, 1).toUpperCase(Locale.ROOT) + key.substring(1);
    }

    private static TextColor color(String raw) {
        if (raw == null) return NamedTextColor.GOLD;
        TextColor color = raw.startsWith("#") ? TextColor.fromHexString(raw) : NamedTextColor.NAMES.value(raw.toLowerCase(Locale.ROOT));
        return color != null ? color : NamedTextColor.GOLD;
    }

    // ------------------------------------------------------------------ Falling

    private void launch(Location ground, Tier forced) {
        Tier tier = forced != null ? forced : pickTier();
        if (tier == null) {
            plugin.getLogger().warning("Supply drop: events.supply-drop.tiers has no tier with a weight above 0, nothing was started.");
            return;
        }

        World world = ground.getWorld();
        double scale = Math.max(0.2, plugin.getConfig().getDouble(PATH + "scale", 0.75));
        double fallHeight = Math.max(10, plugin.getConfig().getDouble(PATH + "fall-height", 100));
        // The whole descent takes this long, whatever the height (a minute by default).
        long fallTicks = Math.max(20L, Math.round(plugin.getConfig().getDouble(PATH + "fall-seconds", 60) * 20));

        Crate made = new Crate(world, ground.clone(), scale, tier);
        this.crates.add(made);
        // Nobody may be near the spot (the drop can be far out). Without a ticket the chunk unloads, the crate is
        // removed with it and the drop silently ends before it lands.
        world.addPluginChunkTicket(ground.getBlockX() >> 4, ground.getBlockZ() >> 4, plugin);
        made.ticket = true;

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

        announce(Component.text("A ").append(Component.text(tier.name(), tier.color()))
                .append(Component.text(" supply crate is falling" + where(ground) + "!")));
        for (Player player : world.getPlayers()) {
            player.playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.6f);
        }

        made.beam = new BukkitRunnable() {
            @Override
            public void run() {
                if (!crates.contains(made)) {
                    cancel();
                    return;
                }
                beam(made);
            }
        }.runTaskTimer(plugin, 0L, 10L);

        final double fromY = startY;
        made.fall = new BukkitRunnable() {
            private long elapsed;

            @Override
            public void run() {
                if (!crates.contains(made) || made.display == null || !made.display.isValid()) {
                    cancel();
                    if (crates.contains(made)) clear(made);
                    return;
                }
                elapsed++;
                if (elapsed >= fallTicks) {
                    made.display.teleport(new Location(world, ground.getX(), restY, ground.getZ()));
                    cancel();
                    land(made);
                    return;
                }
                double next = fromY - (fromY - restY) * ((double) elapsed / fallTicks);
                // Blocks under the crate (a pillar somebody built up to it, a tree trunk it came down on, a ledge) stop
                // it where they are: it lands on them instead of sinking through to the original ground.
                double blocked = obstruction(world, ground.getX(), ground.getZ(), scale, next - centerOffset);
                if (blocked != Double.NEGATIVE_INFINITY) {
                    Location rest = settle(new Location(world, ground.getX(), blocked, ground.getZ()));
                    made.ground.setY(rest.getY());
                    made.display.teleport(new Location(world, ground.getX(), rest.getY() + centerOffset, ground.getZ()));
                    cancel();
                    land(made);
                    return;
                }
                Location now = new Location(world, ground.getX(), next, ground.getZ());
                if (elapsed % 2 == 0) world.spawnParticle(Particle.CLOUD, now, 3, 0.25, 0.1, 0.25, 0.01);
                made.display.teleport(now);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /**
     * Where a crate really rests: the highest ground under any part of its footprint, so a crate dropped on a slope,
     * a ledge, a slab or snow never ends up inside a block. Each of nine points over the crate's width looks down for
     * the first solid block (leaves and liquids are ignored) and takes that block's real top, so half blocks count as
     * half. Anything more than a block and a half above the spot is a wall or a tree trunk, not a floor, and is left
     * out. The x and z stay where they are; only the height changes.
     */
    private Location settle(Location at) {
        World world = at.getWorld();
        double scale = Math.max(0.2, plugin.getConfig().getDouble(PATH + "scale", 0.75));
        double half = 1.0 * scale; // the model is 2 blocks wide at scale 1
        double ceiling = at.getY() + 1.5;
        double best = Double.NEGATIVE_INFINITY;
        double centerTop = Double.NEGATIVE_INFINITY;
        for (int ix = -1; ix <= 1; ix++) {
            for (int iz = -1; iz <= 1; iz++) {
                double top = surfaceTop(world, at.getX() + ix * half, at.getZ() + iz * half, at.getBlockY() + 2);
                if (ix == 0 && iz == 0) centerTop = top;
                if (top <= ceiling && top > best) best = top;
            }
        }
        if (best == Double.NEGATIVE_INFINITY) best = centerTop > Double.NEGATIVE_INFINITY ? centerTop : at.getY();
        Location settled = at.clone();
        settled.setY(best);
        return settled;
    }

    /**
     * The top of a block the falling crate's bottom ({@code bottom}) has just reached, or negative infinity if the
     * way is clear. The nine points over the crate's footprint are checked in the block cell the bottom is in; leaves,
     * liquids and anything passable are skipped, and so are logs at the edges of the footprint (the trunk of a tree
     * next to the spot should not catch the crate up in its branches; a log right under its middle still does).
     */
    private static double obstruction(World world, double x, double z, double scale, double bottom) {
        double half = 1.0 * scale;
        int y = (int) Math.floor(bottom);
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) return Double.NEGATIVE_INFINITY;
        double best = Double.NEGATIVE_INFINITY;
        for (int ix = -1; ix <= 1; ix++) {
            for (int iz = -1; iz <= 1; iz++) {
                Block block = world.getBlockAt((int) Math.floor(x + ix * half), y, (int) Math.floor(z + iz * half));
                if (block.isLiquid() || block.isPassable() || Tag.LEAVES.isTagged(block.getType())) continue;
                if ((ix != 0 || iz != 0) && Tag.LOGS.isTagged(block.getType())) continue;
                double max = 0;
                for (org.bukkit.util.BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
                    max = Math.max(max, box.getMaxY());
                }
                double top = y + max;
                if (max > 0 && top > bottom && top > best) best = top;
            }
        }
        return best;
    }

    /** The top of the first solid block at or below {@code fromY} in the column of x, z (no leaves, no liquids). */
    private static double surfaceTop(World world, double x, double z, int fromY) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int bottom = Math.max(world.getMinHeight(), fromY - 64);
        for (int y = Math.min(fromY, world.getMaxHeight() - 1); y >= bottom; y--) {
            Block block = world.getBlockAt(bx, y, bz);
            if (block.isLiquid() || block.isPassable() || Tag.LEAVES.isTagged(block.getType())) continue;
            VoxelShape shape = block.getCollisionShape();
            if (shape.getBoundingBoxes().isEmpty()) continue;
            double max = 0;
            for (org.bukkit.util.BoundingBox box : shape.getBoundingBoxes()) max = Math.max(max, box.getMaxY());
            return y + max;
        }
        return Double.NEGATIVE_INFINITY;
    }

    /** A tall column in the tier's color on the landing spot, visible from far away. */
    private void beam(Crate made) {
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(made.tier.color().value()), 3f);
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
            text.text(labelText(made));
            text.setBillboard(Display.Billboard.CENTER);
            text.setSeeThrough(false);
            text.setPersistent(false);
            text.setInvulnerable(true);
            text.setGravity(false);
        });

        long despawnTicks = (long) (Math.max(1, plugin.getConfig().getDouble(PATH + "despawn-minutes", 30)) * 60 * 20);
        made.despawn = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!crates.contains(made)) return;
            announce(Component.text("The supply crate was never opened and has vanished."));
            clear(made);
        }, despawnTicks);
    }

    private static Component labelText(Crate made) {
        return Component.text(made.tier.name() + " Supply Crate", made.tier.color(), TextDecoration.BOLD)
                .append(Component.newline())
                .append(Component.text((made.tier.hits() - made.hits) + " hits left", NamedTextColor.GRAY));
    }

    // ------------------------------------------------------------------ Opening

    /** A right click on the crate is a hit. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction box) || !isCrateBox(box)) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        hit(box, event.getPlayer());
    }

    /** A left click on the crate is a hit too (Paper tells us before the attack is worked out). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onAttack(PrePlayerAttackEntityEvent event) {
        if (!(event.getAttacked() instanceof Interaction box) || !isCrateBox(box)) return;
        event.setCancelled(true);
        hit(box, event.getPlayer());
    }

    /** Same left click, for servers where it arrives as damage instead; hit() counts one click only once. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Interaction box) || !isCrateBox(box)) return;
        event.setCancelled(true);
        if (event.getDamager() instanceof Player player) hit(box, player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastHit.remove(event.getPlayer().getUniqueId());
    }

    private boolean isCrateBox(Interaction box) {
        return box.getPersistentDataContainer().has(tag, PersistentDataType.BYTE);
    }

    private void hit(Interaction box, Player player) {
        Crate made = null;
        for (Crate candidate : crates) {
            if (candidate.landed && box.equals(candidate.box)) {
                made = candidate;
                break;
            }
        }
        if (made == null) return;

        // Spam clicking is the point, but one click must not count twice if two events come for it.
        int now = Bukkit.getCurrentTick();
        Integer before = lastHit.put(player.getUniqueId(), now);
        if (before != null && before == now) return;

        made.hits++;
        int needed = made.tier.hits();
        Location at = made.ground.clone().add(0, 0.95 * made.scale, 0);
        made.world.playSound(at, Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.8f,
                0.8f + ThreadLocalRandom.current().nextFloat() * 0.4f);
        made.world.spawnParticle(Particle.BLOCK, at, 6, 0.5 * made.scale, 0.4 * made.scale, 0.5 * made.scale, 0,
                Material.OAK_PLANKS.createBlockData());

        if (made.hits >= needed) {
            open(made, player);
            return;
        }
        player.sendActionBar(Component.text("Breaking the crate  ", made.tier.color())
                .append(bar((double) made.hits / needed))
                .append(Component.text("  " + made.hits + " / " + needed, NamedTextColor.GRAY)));
        // The text only changes every few hits (and for the last ones), so a fast clicker does not flood everyone.
        if (made.hits % 5 == 0 || needed - made.hits <= 10) made.label.text(labelText(made));
    }

    private static Component bar(double fraction) {
        int filled = (int) Math.round(20 * Math.min(1.0, fraction));
        return Component.text("|".repeat(filled), NamedTextColor.GREEN)
                .append(Component.text("|".repeat(20 - filled), NamedTextColor.DARK_GRAY));
    }

    private void open(Crate made, Player opener) {
        Location at = made.ground.clone().add(0, 0.5, 0);
        World world = made.world;
        // A door being smashed in, which is what a crate being broken open sounds like.
        world.playSound(at, Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 2f, 1f);
        world.playSound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 2f, 1f);
        world.spawnParticle(Particle.FIREWORK, at, 60, 0.8, 0.8, 0.8, 0.15);
        world.spawnParticle(Particle.BLOCK, at, 40, 0.8, 0.6, 0.8, 0, Material.OAK_PLANKS.createBlockData());

        // The loot is thrown all around the crate, up to scatter-radius blocks away, instead of in one pile.
        double scatter = Math.max(0, plugin.getConfig().getDouble(PATH + "scatter-radius", 10));
        for (ItemStack item : rollLoot(made.tier)) {
            if (item == null || item.isEmpty()) continue;
            if (scatter <= 0.5) {
                world.dropItemNaturally(at, item);
                continue;
            }
            Location spot = scatterSpot(made, scatter);
            world.spawnParticle(Particle.FIREWORK, spot, 6, 0.2, 0.3, 0.2, 0.03);
            world.dropItem(spot, item, dropped -> dropped.setVelocity(new org.bukkit.util.Vector(0, 0.15, 0)));
        }
        announce(Component.text(opener.getName() + " opend the ")
                .append(Component.text(made.tier.name(), made.tier.color()))
                .append(Component.text(" supply crate" + where(made.ground) + ". ")));
        clear(made);
    }

    /** A random spot on the ground between 2 and {@code radius} blocks from the crate (inside the world border). */
    private Location scatterSpot(Crate made, double radius) {
        World world = made.world;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double min = Math.min(2, radius);
        for (int attempt = 0; attempt < 8; attempt++) {
            double angle = random.nextDouble(0, Math.PI * 2);
            double distance = min + (radius - min) * Math.sqrt(random.nextDouble());
            double x = made.ground.getX() + Math.cos(angle) * distance;
            double z = made.ground.getZ() + Math.sin(angle) * distance;
            Location probe = new Location(world, x, made.ground.getY(), z);
            if (!world.getWorldBorder().isInside(probe)) continue;
            double top = surfaceTop(world, x, z, made.ground.getBlockY() + 6);
            if (top == Double.NEGATIVE_INFINITY) continue;
            return new Location(world, x, top + 0.3, z);
        }
        return made.ground.clone().add(0, 0.5, 0);
    }

    // ------------------------------------------------------------------ Loot

    /**
     * Everything one tier drops, listed in {@code loot}. An entry is a map with a {@code type} (tier-weapon, weapon,
     * kill-token or item) and a {@code count} (how many times it is given, default 1), plus {@code tier} (a weapon
     * tier), {@code id} (a weapon id), {@code material} or {@code min} / {@code max} (an amount) for the type.
     */
    private List<ItemStack> rollLoot(Tier tier) {
        List<ItemStack> loot = new ArrayList<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (Map<?, ?> entry : tier.loot()) {
            int count = Math.max(1, number(entry, "count", 1));
            Object type = entry.get("type");
            if (type != null && type.toString().equalsIgnoreCase("tier-weapon")) {
                // All different while the tier has enough weapons.
                loot.addAll(rewards.randomWeapons(number(entry, "tier", 3), count));
                continue;
            }
            for (int i = 0; i < count; i++) {
                ItemStack item = build(entry, random);
                if (item != null) loot.add(item);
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

    private void announce(Component message) {
        plugin.getServer().broadcast(Component.text("[Supply Drop] ", NamedTextColor.GOLD)
                .append(message.colorIfAbsent(NamedTextColor.YELLOW)));
    }

    /** Removes the crate and everything that belongs to it. */
    private void clear(Crate made) {
        for (BukkitTask task : new BukkitTask[]{made.fall, made.beam, made.despawn}) {
            if (task != null) task.cancel();
        }
        for (Entity part : made.parts()) part.remove();
        crates.remove(made);
        if (made.ticket) {
            made.ticket = false;
            // Two crates can share a chunk, and the plugin holds only one ticket per chunk: let go of it with the last one.
            int cx = made.ground.getBlockX() >> 4;
            int cz = made.ground.getBlockZ() >> 4;
            boolean shared = false;
            for (Crate other : crates) {
                if (other.ticket && other.world.equals(made.world)
                        && (other.ground.getBlockX() >> 4) == cx && (other.ground.getBlockZ() >> 4) == cz) {
                    shared = true;
                    break;
                }
            }
            if (!shared) made.world.removePluginChunkTicket(cx, cz, plugin);
        }
    }
}
