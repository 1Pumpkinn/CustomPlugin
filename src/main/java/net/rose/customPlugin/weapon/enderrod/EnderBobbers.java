package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * The Ender Rod's bobber: a snowball that looks like an ender pearl (the resource pack's {@code ender_bobber} model),
 * so there is no fishing hook to track. It is tagged in its persistent data, never kept in a map, and a task removes
 * it after at most {@link #MAX_FLIGHT_TICKS} ticks, so nothing is left behind.
 */
public final class EnderBobbers {

    private static final double SPEED = 1.7;
    private static final int MAX_FLIGHT_TICKS = 60;
    private static final double LINE_STEP = 0.3;
    private static final Particle.DustOptions LINE_DUST = new Particle.DustOptions(Color.fromRGB(235, 235, 235), 0.6f);

    private final JavaPlugin plugin;
    private final NamespacedKey bobberTag;
    private final ItemStack bobberItem;

    public EnderBobbers(JavaPlugin plugin) {
        this.plugin = plugin;
        this.bobberTag = new NamespacedKey(plugin, "ender_bobber_projectile");

        ItemStack item = new ItemStack(Material.SNOWBALL);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "ender_bobber")); // resource pack model: customplugin:ender_bobber
        item.setItemMeta(meta);
        this.bobberItem = item;
    }

    public boolean isBobber(Projectile projectile) {
        return projectile.getPersistentDataContainer().has(bobberTag, PersistentDataType.BYTE);
    }

    /** Throws the bobber from the player's eyes. */
    public void cast(Player player) {
        World world = player.getWorld();
        Snowball bobber = player.launchProjectile(Snowball.class, player.getEyeLocation().getDirection().multiply(SPEED));
        bobber.setItem(bobberItem);
        bobber.setPersistent(false);
        bobber.getPersistentDataContainer().set(bobberTag, PersistentDataType.BYTE, (byte) 1);

        world.playSound(player.getLocation(), Sound.ENTITY_ENDER_PEARL_THROW, SoundCategory.PLAYERS, 1.0f, 1.1f);

        new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                if (!bobber.isValid() || !player.isOnline()) {
                    bobber.remove();
                    cancel();
                    return;
                }
                if (++ticks > MAX_FLIGHT_TICKS) {
                    bobber.remove();
                    cancel();
                    return;
                }
                bobber.getWorld().spawnParticle(Particle.PORTAL, bobber.getLocation(), 4, 0.1, 0.1, 0.1, 0.3);
                drawLine(player, bobber);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** The fishing line: a thin string of dust from the player's rod hand to the bobber, redrawn every tick. */
    private static void drawLine(Player player, Snowball bobber) {
        Location eye = player.getEyeLocation();
        Vector forward = eye.getDirection().setY(0);
        if (forward.lengthSquared() < 1.0E-4) forward = new Vector(0, 0, 1);
        forward.normalize();
        Vector right = forward.clone().crossProduct(new Vector(0, 1, 0)).normalize(); // the player's right

        Vector start = eye.toVector().add(forward.multiply(0.6)).add(right.multiply(0.35)).add(new Vector(0, -0.45, 0));
        Vector end = bobber.getLocation().toVector();
        Vector span = end.clone().subtract(start);
        double length = span.length();
        if (length < LINE_STEP) return;
        span.normalize();

        World world = bobber.getWorld();
        for (double d = 0; d < length; d += LINE_STEP) {
            // A slight sag in the middle, like a real line.
            double sag = Math.sin(Math.PI * d / length) * Math.min(0.4, length * 0.03);
            Vector point = start.clone().add(span.clone().multiply(d)).add(new Vector(0, -sag, 0));
            world.spawnParticle(Particle.DUST, point.getX(), point.getY(), point.getZ(), 1, 0, 0, 0, 0, LINE_DUST);
        }
    }

    /** The bobber hit a block: the player teleports next to it, onto the face that was hit. */
    public void teleportTo(Player player, Block hit, BlockFace face) {
        if (!player.isOnline() || player.isDead()) return;

        Block feet = face == BlockFace.DOWN ? hit.getRelative(0, -2, 0) : hit.getRelative(face);
        for (int lift = 0; lift < 3; lift++, feet = feet.getRelative(BlockFace.UP)) {
            Location target = feet.getLocation().add(0.5, 0, 0.5);
            if (!fits(feet)) continue;
            if (!target.getWorld().getWorldBorder().isInside(target) || AbilityZone.contains(target)) return;

            Location from = player.getLocation();
            target.setYaw(from.getYaw());
            target.setPitch(from.getPitch());
            effects(from);
            player.teleport(target);
            player.setFallDistance(0f);
            effects(target);
            return;
        }
        // No room to stand there: the cast is simply wasted.
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 0.6f, 1.4f);
    }

    /** The bobber hit a player or mob: the two trade places and keep looking the way they were. */
    public void swap(Player player, LivingEntity victim) {
        if (!player.isOnline() || player.isDead() || !Targets.isValidTarget(player, victim)) return;

        Location mine = player.getLocation();
        Location theirs = victim.getLocation();
        Location toPlayer = theirs.clone();
        toPlayer.setYaw(mine.getYaw());
        toPlayer.setPitch(mine.getPitch());
        Location toVictim = mine.clone();
        toVictim.setYaw(theirs.getYaw());
        toVictim.setPitch(theirs.getPitch());

        effects(mine);
        effects(theirs);
        player.teleport(toPlayer);
        victim.teleport(toVictim);
        player.setFallDistance(0f);
        victim.setFallDistance(0f);
    }

    /** Two blocks of free space, standing on nothing in particular (a ceiling or wall hit still works). */
    private static boolean fits(Block feet) {
        return feet.isPassable() && feet.getRelative(BlockFace.UP).isPassable();
    }

    private static void effects(Location at) {
        World world = at.getWorld();
        Location middle = at.clone().add(0, 1.0, 0);
        world.spawnParticle(Particle.REVERSE_PORTAL, middle, 30, 0.3, 0.5, 0.3, 0.1);
        world.playSound(middle, Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.9f, 1.2f);
    }
}
