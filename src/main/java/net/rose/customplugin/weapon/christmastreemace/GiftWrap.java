package net.rose.customPlugin.weapon.christmastreemace;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The defensive gift: the player is wrapped in a present for {@link #DURATION_TICKS}. While wrapped they can't move
 * or jump, and the listener cancels all damage to them (and from them). The present is the supply crate's model
 * with its own red paper and green ribbon texture ({@code customplugin:present_box}), shown by one item display that
 * follows the player; it pops with fireworks when it ends.
 */
public final class GiftWrap {

    public static final int DURATION_TICKS = 3 * 20;

    /**
     * The model is 2.06 wide and 1.94 tall at scale 1 (the supply crate's size) with its bottom half a block under
     * the item display's origin, so it is shrunk a little to wrap a 1.8 tall player.
     */
    private static final float SCALE = 0.95f;
    private static final double MODEL_HALF_HEIGHT = 0.5 * SCALE;

    private final JavaPlugin plugin;
    private final NamespacedKey speedLockKey;
    private final NamespacedKey jumpLockKey;
    private final Map<UUID, Wrap> wraps = new HashMap<>();
    private final ItemStack presentItem;

    private static final class Wrap {
        private ItemDisplay display;
        private BukkitRunnable task;
    }

    public GiftWrap(JavaPlugin plugin) {
        this.plugin = plugin;
        this.speedLockKey = new NamespacedKey(plugin, "gift_speed_lock");
        this.jumpLockKey = new NamespacedKey(plugin, "gift_jump_lock");

        // The present model from the resource pack (customplugin:item/present_box); the base item is never seen.
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey(plugin, "present_box"));
        stack.setItemMeta(meta);
        this.presentItem = stack;
    }

    public boolean isWrapped(Player player) {
        return wraps.containsKey(player.getUniqueId());
    }

    public void wrap(Player player) {
        unwrap(player, false);

        Wrap wrap = new Wrap();
        wrap.display = spawnPresent(player.getLocation());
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
                if (wrap.display.isValid()) wrap.display.teleport(presentSpot(player.getLocation()));
            }
        };
        wrap.task.runTaskTimer(plugin, 1L, 1L);
    }

    /** Takes the present off. {@code pop} plays the ending effect (not for death, quit or shutdown). */
    public void unwrap(Player player, boolean pop) {
        Wrap wrap = wraps.remove(player.getUniqueId());
        if (wrap == null) return;

        if (wrap.task != null) wrap.task.cancel();
        if (wrap.display != null && wrap.display.isValid()) wrap.display.remove();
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
            if (wrap.display != null && wrap.display.isValid()) wrap.display.remove();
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

    /** Where the display sits: on the player's feet, lifted by half the model's height (its middle is the origin). */
    private static Location presentSpot(Location feet) {
        Location copy = feet.clone();
        copy.setYaw(0f);
        copy.setPitch(0f);
        return copy.add(0, MODEL_HALF_HEIGHT, 0);
    }

    private ItemDisplay spawnPresent(Location feet) {
        return feet.getWorld().spawn(presentSpot(feet), ItemDisplay.class, display -> {
            display.setItemStack(presentItem.clone());
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBrightness(new Display.Brightness(12, 12));
            display.setPersistent(false);
            display.setTeleportDuration(1);
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(SCALE, SCALE, SCALE), new Quaternionf()));
        });
    }
}
