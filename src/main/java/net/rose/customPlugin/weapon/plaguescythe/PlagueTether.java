package net.rose.customPlugin.weapon.plaguescythe;

import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.combat.CombatTeleportGuard;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Plague Scythe's tether: the player or mob the owner is looking at is bound to them for {@link #DURATION_TICKS}.
 * They are pulled back (by velocity only, never teleported) whenever they get further than {@link #LEASH} blocks from
 * the owner, however far away they end up (an ender pearl, a big knockback...), and are poisoned for the whole time.
 * The owner can't abuse it by standing in a hole or trap: the pull never moves them through solid blocks. A
 * tethered one doesn't get stuck in cobwebs (or sweet berry bushes, powder snow) while being pulled: those blocks
 * slow and zero the velocity of whatever is inside them, on the server and on the player's own client, so
 * while the victim is in or about to enter one, the pull moves them in small, collision-checked steps instead of by
 * velocity, which they ignore. No block is ever changed. Mobs that
 * poison can't affect (undead, spiders...) take the same damage as true damage instead, never below half a heart, as
 * poison would. It ends early when the owner dies or leaves, or the tethered one dies, leaves, changes world, enters
 * the spawn zone or is no longer a valid target.
 */
public final class PlagueTether {

    public static final int DURATION_TICKS = 10 * 20;
    public static final double LEASH = 6.0;
    private static final double AIM_RANGE = 20.0;            // how far away the target can be
    private static final double AIM_RAY_SIZE = 0.5;          // the crosshair has to be on the target, the first one it touches is tethered
    private static final double MAX_PULL = 1.0;              // blocks per tick
    private static final int LINE_EVERY_TICKS = 5;
    private static final double LINE_SPACING = 1.0;
    private static final int POISON_INTERVAL_TICKS = 25;     // Poison I: 1 health every 25 ticks
    private static final double POISON_DAMAGE = 1.0;
    private static final double STICKY_LOOKAHEAD = 4.0;      // how many ticks of pull ahead a sticky block is looked for (covers ping)
    /** Blocks that slow whatever is inside them and zero its velocity, so a velocity pull can't get through them. */
    private static final Set<Material> STICKY = Set.of(Material.COBWEB, Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW);

    private final JavaPlugin plugin;
    private final Map<UUID, Tether> tethers = new HashMap<>(); // owner -> tether

    public PlagueTether(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Tethers the valid player or mob under the owner's crosshair. False (nothing happens) if there is none. */
    public boolean start(Player owner) {
        LivingEntity victim = Aim.lookedAt(owner, AIM_RANGE, AIM_RAY_SIZE);
        if (victim == null) return false;

        Tether old = tethers.get(owner.getUniqueId());
        if (old != null) old.end();
        Tether tether = new Tether(owner, victim);
        tethers.put(owner.getUniqueId(), tether);
        tether.runTaskTimer(plugin, 1L, 1L);

        // false when the victim can't be poisoned: the tether then deals the damage itself.
        tether.poisoned = victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, DURATION_TICKS, 0));
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_WITCH_THROW, SoundCategory.PLAYERS, 1f, 0.7f);
        return true;
    }

    /** Ends every tether the player is part of (as owner or as the tethered one). */
    public void endFor(Player player) {
        for (Tether tether : new ArrayList<>(tethers.values())) {
            if (tether.owner.getUniqueId().equals(player.getUniqueId())
                    || tether.victim.getUniqueId().equals(player.getUniqueId())) {
                tether.end();
            }
        }
    }

    public void endAll() {
        for (Tether tether : new ArrayList<>(tethers.values())) tether.end();
        tethers.clear();
    }

    private static Location centre(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.5, 0);
    }

    private final class Tether extends BukkitRunnable {
        private final Player owner;
        private final LivingEntity victim;
        private boolean poisoned = true;
        private int ticks = 0;
        private boolean ended = false;

        private Tether(Player owner, LivingEntity victim) {
            this.owner = owner;
            this.victim = victim;
        }

        @Override
        public void run() {
            if (ticks++ >= DURATION_TICKS
                    || !owner.isOnline() || owner.isDead()
                    || Targets.isGone(victim) || !Targets.isValidTarget(owner, victim)
                    || !owner.getWorld().equals(victim.getWorld())) {
                end();
                return;
            }

            Location from = centre(owner);
            Location to = centre(victim);
            double distance = from.distance(to);
            if (distance > LEASH) {
                Vector pull = from.toVector().subtract(to.toVector()).normalize()
                        .multiply(Math.min(MAX_PULL, 0.25 + (distance - LEASH) * 0.35));
                // Velocity gets zeroed inside a web, so there the victim is stepped along instead.
                if (!(nearSticky(pull) && stepAlong(pull))) victim.setVelocity(pull);
            }
            if (!poisoned && ticks % POISON_INTERVAL_TICKS == 0 && victim.getHealth() > POISON_DAMAGE) {
                TrueDamage.apply(victim, POISON_DAMAGE, owner);
            }
            if (ticks % LINE_EVERY_TICKS == 0) drawLine(from, centre(victim));
        }

        /** True if a web-like block is in the victim or in the way of this pull. */
        private boolean nearSticky(Vector pull) {
            BoundingBox box = victim.getBoundingBox()
                    .expandDirectional(pull.clone().multiply(STICKY_LOOKAHEAD))
                    .expand(0.1);
            World world = victim.getWorld();
            for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++) {
                for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++) {
                    for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                        if (STICKY.contains(world.getBlockAt(x, y, z).getType())) return true;
                    }
                }
            }
            return false;
        }

        /**
         * Moves the victim one step of the pull by teleport, shortened until it doesn't end inside a solid block, so
         * sticky blocks can't zero it. False (nothing moved) if even a short step is blocked or the teleport was
         * refused, and the caller pulls by velocity as usual.
         */
        private boolean stepAlong(Vector pull) {
            Vector step = pull.clone();
            for (int i = 0; i < 3 && blockedAt(step); i++) step.multiply(0.5);
            if (blockedAt(step)) return false;

            Location to = victim.getLocation().add(step);
            boolean[] moved = new boolean[1];
            CombatTeleportGuard.allow(() -> moved[0] = victim.teleport(to));
            if (moved[0]) victim.setVelocity(pull); // keeps them going once they are out of the web
            return moved[0];
        }

        /** True if the victim, moved by {@code step}, would overlap a solid block. */
        private boolean blockedAt(Vector step) {
            BoundingBox box = victim.getBoundingBox().shift(step).expand(-0.001);
            World world = victim.getWorld();
            for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++) {
                for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++) {
                    for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                        Block block = world.getBlockAt(x, y, z);
                        if (block.isPassable()) continue;
                        if (block.getCollisionShape().overlaps(box.clone().shift(-x, -y, -z))) return true;
                    }
                }
            }
            return false;
        }

        private void drawLine(Location from, Location to) {
            World world = from.getWorld();
            Vector delta = to.toVector().subtract(from.toVector());
            double length = delta.length();
            if (length < 0.1) return;
            Vector step = delta.clone().normalize().multiply(LINE_SPACING);
            Location point = from.clone();
            for (double travelled = 0; travelled < length; travelled += LINE_SPACING) {
                world.spawnParticle(Particle.COPPER_FIRE_FLAME, point, 1, 0, 0, 0, 0);
                point.add(step);
            }
        }

        private void end() {
            if (ended) return;
            ended = true;
            tethers.remove(owner.getUniqueId(), this);
            if (!isCancelled()) cancel();
        }
    }
}