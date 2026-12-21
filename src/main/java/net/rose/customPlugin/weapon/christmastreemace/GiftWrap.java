package net.rose.customPlugin.weapon.christmastreemace;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The defensive gift: the player is wrapped in a present for {@link #DURATION_TICKS}. While wrapped they can't move
 * or jump, and the listener cancels all damage to them (and from them). The present is built from block displays
 * (red box, green ribbon, bow) and follows the player; it pops with fireworks when it ends.
 */
public final class GiftWrap {

    public static final int DURATION_TICKS = 3 * 20;

    private static final Material BOX = Material.RED_CONCRETE;
    private static final Material RIBBON = Material.GREEN_CONCRETE;
    private static final Material KNOT = Material.YELLOW_CONCRETE;

    private final JavaPlugin plugin;
    private final NamespacedKey speedLockKey;
    private final NamespacedKey jumpLockKey;
    private final Map<UUID, Wrap> wraps = new HashMap<>();

    private static final class Wrap {
        private final List<BlockDisplay> parts = new ArrayList<>();
        private BukkitRunnable task;
    }

    public GiftWrap(JavaPlugin plugin) {
        this.plugin = plugin;
        this.speedLockKey = new NamespacedKey(plugin, "gift_speed_lock");
        this.jumpLockKey = new NamespacedKey(plugin, "gift_jump_lock");
    }

    public boolean isWrapped(Player player) {
        return wraps.containsKey(player.getUniqueId());
    }

    public void wrap(Player player) {
        unwrap(player, false);

        Wrap wrap = new Wrap();
        Location base = flat(player.getLocation());
        // box, then two ribbons (a hair bigger, so they sit on the box without flickering), then the bow
        wrap.parts.add(part(base, BOX, -0.65f, 0f, -0.65f, 1.3f, 2.1f, 1.3f));
        wrap.parts.add(part(base, RIBBON, -0.15f, -0.02f, -0.67f, 0.3f, 2.14f, 1.34f));
        wrap.parts.add(part(base, RIBBON, -0.67f, -0.03f, -0.15f, 1.34f, 2.15f, 0.3f));
        wrap.parts.add(part(base, RIBBON, -0.45f, 2.1f, -0.1f, 0.4f, 0.35f, 0.2f));
        wrap.parts.add(part(base, RIBBON, 0.05f, 2.1f, -0.1f, 0.4f, 0.35f, 0.2f));
        wrap.parts.add(part(base, KNOT, -0.1f, 2.1f, -0.12f, 0.2f, 0.3f, 0.24f));
        wraps.put(player.getUniqueId(), wrap);

        lock(player);
        player.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_WOOL_PLACE, 1.2f, 0.8f);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.3f);
        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1, 0), 25, 0.5, 0.8, 0.5, 0.05);

        wrap.task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead()) {
                    unwrap(player, false);
                    return;
                }
                if (++ticks >= DURATION_TICKS) {
                    unwrap(player, true);
                    return;
                }
                Location feet = flat(player.getLocation());
                for (BlockDisplay part : wrap.parts) part.teleport(feet);
            }
        };
        wrap.task.runTaskTimer(plugin, 1L, 1L);
    }

    /** Takes the present off. {@code pop} plays the ending effect (not for death, quit or shutdown). */
    public void unwrap(Player player, boolean pop) {
        Wrap wrap = wraps.remove(player.getUniqueId());
        if (wrap == null) return;

        if (wrap.task != null) wrap.task.cancel();
        for (BlockDisplay part : wrap.parts) {
            if (part.isValid()) part.remove();
        }
        unlock(player);

        if (pop) {
            Location centre = player.getLocation().add(0, 1, 0);
            player.getWorld().playSound(centre, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1.1f);
            player.getWorld().playSound(centre, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1f, 1.4f);
            player.getWorld().spawnParticle(Particle.FIREWORK, centre, 60, 0.7, 0.9, 0.7, 0.12);
            player.getWorld().spawnParticle(Particle.END_ROD, centre, 30, 0.7, 0.9, 0.7, 0.08);
        }
    }

    public void shutdown() {
        for (UUID id : new ArrayList<>(wraps.keySet())) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null) {
                unwrap(player, false);
                continue;
            }
            Wrap wrap = wraps.remove(id);
            if (wrap == null) continue;
            if (wrap.task != null) wrap.task.cancel();
            for (BlockDisplay part : wrap.parts) {
                if (part.isValid()) part.remove();
            }
        }
        wraps.clear();
    }

    private void lock(Player player) {
        addLock(player.getAttribute(Attribute.MOVEMENT_SPEED), speedLockKey);
        addLock(player.getAttribute(Attribute.JUMP_STRENGTH), jumpLockKey);
    }

    private void unlock(Player player) {
        AttributeInstance speed = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(speedLockKey);
        AttributeInstance jump = player.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) jump.removeModifier(jumpLockKey);
    }

    private static void addLock(AttributeInstance attribute, NamespacedKey key) {
        if (attribute == null || attribute.getModifier(key) != null) return;
        attribute.addTransientModifier(new AttributeModifier(
                key, -1.0, AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
    }

    /** A copy with no yaw or pitch: the present stays square, whichever way the player looks. */
    private static Location flat(Location location) {
        Location copy = location.clone();
        copy.setYaw(0f);
        copy.setPitch(0f);
        return copy;
    }

    /** One block display, offset and stretched from the player's feet. A block display's corner sits on the entity. */
    private static BlockDisplay part(Location at, Material material, float x, float y, float z,
                                     float sx, float sy, float sz) {
        return at.getWorld().spawn(at, BlockDisplay.class, display -> {
            display.setBlock(material.createBlockData());
            display.setBrightness(new Display.Brightness(12, 12));
            display.setPersistent(false);
            display.setTeleportDuration(1);
            display.setTransformation(new Transformation(new Vector3f(x, y, z), new Quaternionf(),
                    new Vector3f(sx, sy, sz), new Quaternionf()));
        });
    }
}
