package net.rose.customPlugin.weapon.metalicmace;

import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Metalic Mace's chain: a visual chain for the pull, and a bind on the pulled player that stops them jumping
 * (jump strength is zeroed) and stops them using wind charges (checked through {@link #isChained(Player)}), both
 * for 3 seconds. The pull itself no longer slows anyone.
 */
public final class ChainEffects {

    private static final int BIND_TICKS = 60;               // 3s no jumping or wind charges

    /** What a {@link Link} is drawn with: the item model, how thick it is drawn and how fast it twists. */
    public enum LinkStyle {
        /** The Metalic Mace's iron chain (customplugin:item/chain). Width is scaled so it reads from a distance; it twists ~1 turn a second. */
        CHAIN("chain", 1.5f, 0.35f, 2, 0.0),
        /** The Harpoon's lead (customplugin:item/lead_rope): a thin brown rope that does not twist. */
        LEAD("lead_rope", 1.0f, 0f, 1, 1.0),
        /** The Christmas Tree Mace's ornament chain (customplugin:item/festive_chain): red and green links, same twist as the iron chain. */
        FESTIVE("festive_chain", 1.5f, 0.35f, 2, 0.0);

        private final String model;
        private final float thickness;
        private final float spinPerTick; // radians the link twists around its own length each tick
        /**
         * Ticks a segment glides to its new place over (position and pose use the same time, so segments stay in line).
         * Without it the rope only moves 20 times a second and visibly stutters against a moving player.
         */
        private final int smoothingTicks;
        /**
         * 0 spreads the segments evenly over the whole length (so they all move when one is added or removed). Above 0 every
         * segment is this long, counted from the start, and only the last one stretches: nothing already placed ever moves.
         */
        private final double segmentLength;

        LinkStyle(String model, float thickness, float spinPerTick, int smoothingTicks, double segmentLength) {
            this.model = model;
            this.thickness = thickness;
            this.spinPerTick = spinPerTick;
            this.smoothingTicks = smoothingTicks;
            this.segmentLength = segmentLength;
        }
    }

    /** The long axis of customplugin:item/chain as modelled (it lies along X). Change this if the model is turned. */
    private static final Vector3f MODEL_AXIS = new Vector3f(1f, 0f, 0f);

    private final JavaPlugin plugin;
    private final NamespacedKey jumpLockKey;
    private final Map<LinkStyle, ItemStack> linkItems = new EnumMap<>(LinkStyle.class);
    private final Map<UUID, Bind> binds = new HashMap<>();
    private final Set<Link> links = new HashSet<>();

    public ChainEffects(JavaPlugin plugin) {
        this.plugin = plugin;
        this.jumpLockKey = new NamespacedKey(plugin, "chain_jump_lock");

        // The link models from the resource pack (customplugin:item/chain, customplugin:item/lead_rope); the base item is never seen.
        for (LinkStyle style : LinkStyle.values()) {
            ItemStack stack = new ItemStack(Material.STICK);
            ItemMeta meta = stack.getItemMeta();
            meta.setItemModel(new NamespacedKey(plugin, style.model));
            stack.setItemMeta(meta);
            linkItems.put(style, stack);
        }
    }

    /** Whether the player is currently bound by somebody's chain. */
    public boolean isChained(Player player) {
        return binds.containsKey(player.getUniqueId());
    }

    /** A chain stretched between two moving points (used for the pull). Call {@link Link#remove()} when done. */
    public Link createLink() {
        return createLink(LinkStyle.CHAIN);
    }

    /** Like {@link #createLink()}, drawn with the given style (e.g. the Harpoon's lead). */
    public Link createLink(LinkStyle style) {
        Link link = new Link(style);
        links.add(link);
        return link;
    }

    /** Stops the target jumping or using wind charges for 3 seconds. */
    public void bind(Player caster, LivingEntity target) {
        if (!Targets.canTarget(caster, target)) return;
        release(target);

        Bind bind = new Bind();
        binds.put(target.getUniqueId(), bind);

        lockJump(target);

        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_ANVIL_LAND, 1f, 0.7f);
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.6f);

        bind.task = new BukkitRunnable() {
            private int ticks = 0;

            @Override
            public void run() {
                if (Targets.isGone(target) || ticks >= BIND_TICKS) {
                    release(target);
                    return;
                }
                ticks++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Frees a player from any bind (e.g. on quit). */
    public void clear(Player player) {
        release(player);
    }

    /** Frees everyone; call from onDisable. */
    public void shutdown() {
        for (Link link : new ArrayList<>(links)) link.remove();
        for (UUID id : new ArrayList<>(binds.keySet())) {
            if (Bukkit.getEntity(id) instanceof LivingEntity living) release(living);
        }
        binds.clear();
    }

    private void release(LivingEntity target) {
        Bind bind = binds.remove(target.getUniqueId());
        if (bind == null) return;
        if (bind.task != null) bind.task.cancel();
        unlockJump(target);
    }

    private void lockJump(LivingEntity player) {
        AttributeInstance jump = player.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump == null || jump.getModifier(jumpLockKey) != null) return;
        jump.addTransientModifier(new AttributeModifier(
                jumpLockKey, -1.0, AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
    }

    private void unlockJump(LivingEntity player) {
        AttributeInstance jump = player.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) jump.removeModifier(jumpLockKey);
    }

    /** A copy with no yaw or pitch: a display's own rotation turns the model, so it must not follow where a player looks. */
    private static Location flat(Location location) {
        Location copy = location.clone();
        copy.setYaw(0f);
        copy.setPitch(0f);
        return copy;
    }

    /**
     * Spawns a chain segment already pointing the right way. The transformation is set before the entity is
     * added and without an interpolation start, so it never shows (or swings in from) the default upright pose.
     */
    private ItemDisplay spawnSegment(LinkStyle style, Location at, Vector direction, double length, float roll) {
        ItemDisplay display = at.getWorld().spawn(flat(at), ItemDisplay.class, spawned -> {
            spawned.setItemStack(linkItems.get(style).clone());
            spawned.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            spawned.setBrightness(new Display.Brightness(15, 15));
            spawned.setPersistent(false);
            spawned.setTeleportDuration(0);
            spawned.setInterpolationDuration(0);
            spawned.setTransformation(transformation(style, direction, length, roll));
        });
        // Smoothing is turned on a tick later, once the client has the first pose.
        if (style.smoothingTicks > 0) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!display.isValid()) return;
                display.setTeleportDuration(style.smoothingTicks);
                display.setInterpolationDuration(style.smoothingTicks);
            });
        }
        return display;
    }

    /** Points the chain model's long axis along direction and stretches it to length. Item displays centre the model on the entity. */
    private static Transformation transformation(LinkStyle style, Vector direction, double length, float roll) {
        Quaternionf rotation = new Quaternionf().rotationTo(
                MODEL_AXIS,
                new Vector3f((float) direction.getX(), (float) direction.getY(), (float) direction.getZ()));
        // Twist around the chain's own length first, then point it along direction.
        rotation.rotateAxis(roll, MODEL_AXIS);
        Vector3f scale = new Vector3f((float) length, style.thickness, style.thickness);
        return new Transformation(new Vector3f(), rotation, scale, new Quaternionf());
    }

    private static void orient(ItemDisplay display, LinkStyle style, Vector direction, double length, float roll) {
        display.setInterpolationDelay(0);
        display.setTransformation(transformation(style, direction, length, roll));
    }

    /** Link models laid end to end between two points, reused and restretched on every update. */
    public final class Link {
        private final LinkStyle style;
        private final List<ItemDisplay> segments = new ArrayList<>();
        private float roll = 0f;

        private Link(LinkStyle style) {
            this.style = style;
        }

        public void update(Location from, Location to) {
            Vector delta = to.toVector().subtract(from.toVector());
            double length = delta.length();
            if (length < 0.05) return;

            boolean fixed = style.segmentLength > 0;
            int count = Math.max(1, (int) Math.ceil(length / (fixed ? style.segmentLength : 1.0)));
            while (segments.size() > count) {
                segments.remove(segments.size() - 1).remove();
            }

            roll += style.spinPerTick;
            Vector direction = delta.multiply(1.0 / length);
            for (int i = 0; i < count; i++) {
                // Fixed segments start every segmentLength from the hand, the last one taking whatever is left;
                // otherwise they share the length evenly.
                double start = fixed ? i * style.segmentLength : length / count * i;
                double segmentLength = fixed ? Math.min(style.segmentLength, length - start) : length / count;
                Location middle = flat(from).add(direction.clone().multiply(start + segmentLength / 2));
                if (i >= segments.size()) {
                    segments.add(spawnSegment(style, middle, direction, segmentLength, roll)); // born in the right pose
                    continue;
                }

                ItemDisplay display = segments.get(i);
                orient(display, style, direction, segmentLength, roll);
                display.teleport(middle);
            }
        }

        public void remove() {
            for (ItemDisplay display : segments) {
                display.remove();
            }
            segments.clear();
            links.remove(this);
        }
    }

    private static final class Bind {
        private BukkitTask task;
    }
}
