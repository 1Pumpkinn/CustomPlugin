package net.rose.customPlugin.weapon.christmastreemace;

import net.rose.customPlugin.weapon.metalicmace.ChainEffects;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The movement gift: an ornament is thrown at the block the player is looking at, the chain pulls tight and drags the
 * player to it (same feel as the Metalic Mace's grapple). Uses the Metalic Mace's chain model for the chain itself.
 */
public final class OrnamentChain {

    private static final int RANGE = 35;                 // how far away a block can be to chain to it
    private static final double SPEED = 1.6;             // blocks per tick
    private static final double STOP_DISTANCE = 1.6;     // from the middle of the player to the point
    private static final double MIN_START_DISTANCE = STOP_DISTANCE + 1.0;
    private static final int MAX_TICKS = 40;
    private static final int STUCK_TICKS = 4;            // no progress for this long (blocked) ends the pull
    private static final double EXIT_SPEED = 0.3;        // fraction of the pull's speed kept when it ends
    private static final double HAND_DROP = 0.65;        // the chain leaves this far below the eyes
    private static final float ORNAMENT_SCALE = 1.3f;

    /** The ornament ball models in the resource pack (customplugin:item/ornament_red, ...); one is picked per throw. */
    private static final String[] ORNAMENT_MODELS = {"ornament_red", "ornament_green", "ornament_gold"};

    private record Active(BukkitRunnable task, ChainEffects.Link link, ItemDisplay ornament) {
        void stop() {
            task.cancel();
            link.remove();
            if (ornament.isValid()) ornament.remove();
        }
    }

    private final JavaPlugin plugin;
    private final ChainEffects chains;
    private final Map<UUID, Active> active = new HashMap<>();

    public OrnamentChain(JavaPlugin plugin, ChainEffects chains) {
        this.plugin = plugin;
        this.chains = chains;
    }

    /** The point to chain to: the block the player looks at, or null if there is none in range or it is too close. */
    public Location findAnchor(Player player) {
        Location eye = player.getEyeLocation();
        RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), RANGE, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlock() == null) return null;

        // A touch off the surface so a floor point is above the floor and a wall point is in front of the wall.
        Vector normal = hit.getHitBlockFace() == null ? new Vector() : hit.getHitBlockFace().getDirection();
        Location point = hit.getHitPosition().add(normal.multiply(0.1)).toLocation(player.getWorld());

        Location middle = player.getLocation().add(0, player.getHeight() * 0.5, 0);
        return middle.distance(point) <= MIN_START_DISTANCE ? null : point;
    }

    public void start(Player player, Location point) {
        cancel(player);

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 1.2f);
        player.getWorld().playSound(point, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.5f);
        player.getWorld().spawnParticle(Particle.END_ROD, point, 12, 0.2, 0.2, 0.2, 0.05);

        ChainEffects.Link link = chains.createLink(ChainEffects.LinkStyle.FESTIVE);
        ItemDisplay ornament = spawnOrnament(point);

        BukkitRunnable task = new BukkitRunnable() {
            private int ticks = 0;
            private int stuck = 0;
            private double lastDistance = Double.MAX_VALUE;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || !player.getWorld().equals(point.getWorld())) {
                    end(false);
                    return;
                }

                Location middle = player.getLocation().add(0, player.getHeight() * 0.5, 0);
                double distance = middle.distance(point);

                stuck = distance < lastDistance - 0.05 ? 0 : stuck + 1;
                lastDistance = distance;

                if (distance <= STOP_DISTANCE || stuck >= STUCK_TICKS || ticks >= MAX_TICKS) {
                    end(true);
                    return;
                }

                Location hand = player.getEyeLocation().subtract(0, HAND_DROP, 0);
                link.update(hand, point);

                Vector toward = point.toVector().subtract(middle.toVector()).normalize();
                player.setVelocity(toward.multiply(SPEED));
                player.setFallDistance(0f); // the pull itself never causes fall damage
                ticks++;
            }

            private void end(boolean keepMomentum) {
                if (keepMomentum) {
                    player.setVelocity(player.getVelocity().multiply(EXIT_SPEED));
                    player.setFallDistance(0f);
                    player.getWorld().playSound(point, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 0.8f, 1.6f);
                }
                Active current = active.get(player.getUniqueId());
                if (current != null && current.task() == this) active.remove(player.getUniqueId());
                cancel();
                link.remove();
                if (ornament.isValid()) ornament.remove();
            }
        };
        active.put(player.getUniqueId(), new Active(task, link, ornament));
        task.runTaskTimer(plugin, 0L, 1L);
    }

    /** Ends the player's chain (death, quit). */
    public void cancel(Player player) {
        Active current = active.remove(player.getUniqueId());
        if (current != null) current.stop();
    }

    public void shutdown() {
        for (Active current : new ArrayList<>(active.values())) current.stop();
        active.clear();
    }

    /** An ornament ball (resource pack model) hanging at the end of the chain. */
    private ItemDisplay spawnOrnament(Location at) {
        ItemStack stack = new ItemStack(Material.STICK); // the base item is never seen, the model replaces it
        ItemMeta meta = stack.getItemMeta();
        String model = ORNAMENT_MODELS[ThreadLocalRandom.current().nextInt(ORNAMENT_MODELS.length)];
        meta.setItemModel(new NamespacedKey(plugin, model));
        stack.setItemMeta(meta);

        return at.getWorld().spawn(at, ItemDisplay.class, display -> {
            display.setItemStack(stack);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setBillboard(Display.Billboard.VERTICAL); // turns to face you but the cap stays up
            display.setBrightness(new Display.Brightness(15, 15));
            display.setPersistent(false);
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(ORNAMENT_SCALE), new Quaternionf()));
        });
    }
}
