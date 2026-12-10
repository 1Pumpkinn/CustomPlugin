package net.rose.customPlugin.weapon.plaguescythe;

import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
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
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * The Plague Scythe's tether: the player or mob the owner is looking at is bound to them for {@link #DURATION_TICKS}.
 * They are pulled back (by velocity only, never teleported) whenever they get further than {@link #LEASH} blocks from
 * the owner, however far away they end up (an ender pearl, a big knockback...), and are poisoned for the whole time.
 * Nothing teleports them, so the owner can't abuse it by standing in a hole or trap. A tethered player isn't slowed
 * by cobwebs while being pulled: the webs around them and along the pull are shown to them alone as air (the world
 * keeps them, everyone else still sees them), because players move client-side and their own client applies the
 * cobweb slowdown. The webs are shown again once they are clear of them or the tether ends. Mobs that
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
    private static final double WEB_LOOKAHEAD = 3.0;         // how many ticks of pull ahead webs are hidden for
    private static final int WEB_RESTORE_TICKS = 10;         // a hidden web comes back after this long unneeded
    private static final BlockData AIR = Material.AIR.createBlockData();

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
        private final Map<Block, Integer> hiddenWebs = new HashMap<>(); // web -> last tick it was needed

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
                victim.setVelocity(pull);
                if (victim instanceof Player player) hideWebs(player, pull);
            }
            if (victim instanceof Player player) restoreWebs(player, false);
            if (!poisoned && ticks % POISON_INTERVAL_TICKS == 0 && victim.getHealth() > POISON_DAMAGE) {
                TrueDamage.apply(victim, POISON_DAMAGE, owner);
            }
            if (ticks % LINE_EVERY_TICKS == 0) drawLine(from, centre(victim));
        }

        /** Shows the webs in the player's path as air to them alone, so their client doesn't slow the pull down. */
        private void hideWebs(Player player, Vector pull) {
            BoundingBox box = player.getBoundingBox()
                    .expandDirectional(pull.clone().multiply(WEB_LOOKAHEAD))
                    .expand(0.1);
            World world = player.getWorld();
            for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++) {
                for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++) {
                    for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                        Block block = world.getBlockAt(x, y, z);
                        if (block.getType() != Material.COBWEB) continue;
                        if (hiddenWebs.put(block, ticks) == null) player.sendBlockChange(block.getLocation(), AIR);
                    }
                }
            }
        }

        /**
         * Shows hidden webs to the player again (as whatever the block really is now): once they're not needed and the
         * player isn't inside them, after {@link #WEB_RESTORE_TICKS} unneeded either way, or all of them when forced.
         */
        private void restoreWebs(Player player, boolean all) {
            if (hiddenWebs.isEmpty()) return;
            BoundingBox box = player.getBoundingBox();
            Iterator<Map.Entry<Block, Integer>> it = hiddenWebs.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Block, Integer> entry = it.next();
                Block block = entry.getKey();
                int unneeded = ticks - entry.getValue();
                boolean inside = block.getWorld().equals(player.getWorld())
                        && box.overlaps(BoundingBox.of(block));
                if (all || unneeded >= WEB_RESTORE_TICKS || (unneeded > 0 && !inside)) {
                    if (player.isOnline() && block.getWorld().equals(player.getWorld())) {
                        player.sendBlockChange(block.getLocation(), block.getBlockData());
                    }
                    it.remove();
                }
            }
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
            if (victim instanceof Player player) restoreWebs(player, true);
            if (!isCancelled()) cancel();
        }
    }
}