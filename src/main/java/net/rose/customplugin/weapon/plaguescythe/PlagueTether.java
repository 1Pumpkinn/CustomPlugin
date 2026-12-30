package net.rose.customplugin.weapon.plaguescythe;

import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.motion.Glide;
import net.rose.customplugin.api.target.Aim;
import net.rose.customplugin.api.target.Targets;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Poisons the aimed target for {@link #DURATION_TICKS} and pulls them back (velocity only) past {@link #LEASH}
 * blocks. Mobs immune to poison take true damage instead.
 *
 * <p>So cobwebs, berry bushes and powder snow don't hold a pulled player, only their client is told those blocks
 * are air. Mobs get a stronger pull instead.
 */
public final class PlagueTether {

    public static final int DURATION_TICKS = 5 * 20;
    public static final double LEASH = 6.0;
    private static final double AIM_RANGE = 20.0;            // max target distance
    private static final double AIM_RAY_SIZE = 0.5;          // aim hitbox size
    private static final double MAX_PULL = 1.0;              // blocks per tick
    private static final int PLAYER_PULL_EVERY_TICKS = 3;    // how often the player pull is re-sent
    private static final String GLIDE_ID = "plague_tether";
    private static final int LINE_EVERY_TICKS = 5;
    private static final double LINE_SPACING = 1.0;
    private static final int POISON_INTERVAL_TICKS = 25;     // Poison I: 1 health per 25 ticks
    private static final double POISON_DAMAGE = 1.0;
    // The server still slows players in webs and rejects large moves
    // ("moved wrongly"), so pull slower inside one.
    private static final double STUCK_PLAYER_SPEED = 0.25;   // blocks per tick
    private static final double STUCK_MOB_SPEED = 0.4;       // blocks per tick
    private static final double HIDE_LOOKAHEAD = 4.0;        // ticks ahead to hide, covers ping
    private static final int HIDE_RESEND_TICKS = 5;          // resend in case real blocks were sent
    private static final int RESTORE_AFTER_TICKS = 10;       // ticks without a pull before restoring
    /** Blocks that slow entities. */
    private static final Set<Material> STICKY = Set.of(Material.COBWEB, Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW);

    private final JavaPlugin plugin;
    private final Map<UUID, Tether> tethers = new HashMap<>(); // owner -> tether

    public PlagueTether(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Tethers the aimed target. False if none. */
    public boolean start(Player owner) {
        LivingEntity victim = Aim.crosshairTarget(owner, AIM_RANGE, AIM_RAY_SIZE);
        if (victim == null) return false;

        Tether old = tethers.get(owner.getUniqueId());
        if (old != null) old.end();
        Tether tether = new Tether(owner, victim);
        tethers.put(owner.getUniqueId(), tether);
        tether.runTaskTimer(plugin, 1L, 1L);

        // false if immune to poison; the tether deals damage instead
        tether.poisoned = victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, DURATION_TICKS, 0));
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_WITCH_THROW, SoundCategory.PLAYERS, 1f, 0.7f);
        return true;
    }

    /** Ends tethers where the player is owner or target. */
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
        private final Set<Block> hidden = new HashSet<>(); // blocks the player currently sees as air
        private int slackTicks = 0;
        private Vector sent;          // last pull sent, null while slack
        private int sinceSent = 0;

        private Tether(Player owner, LivingEntity victim) {
            this.owner = owner;
            this.victim = victim;
        }

        @Override
        public void run() {
            if (ticks++ >= DURATION_TICKS
                    || !owner.isOnline() || owner.isDead()
                    || Targets.isGone(victim) || !Targets.canTarget(owner, victim)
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
                slackTicks = 0;
                if (victim instanceof Player player) pullPlayer(player, pull);
                else pullMob(pull);
            } else {
                loosen();
                if (++slackTicks == RESTORE_AFTER_TICKS) restore();
            }
            if (!poisoned && ticks % POISON_INTERVAL_TICKS == 0 && victim.getHealth() > POISON_DAMAGE) {
                TrueDamage.apply(victim, POISON_DAMAGE, owner);
            }
            if (ticks % LINE_EVERY_TICKS == 0) drawLine(from, centre(victim));
        }

        private void pullPlayer(Player player, Vector pull) {
            hideSticky(player, pull);
            boolean inside = !stickyIn(player.getBoundingBox().expand(-0.001)).isEmpty();
            if (inside && pull.length() > STUCK_PLAYER_SPEED) pull.normalize().multiply(STUCK_PLAYER_SPEED);
            // sending every tick rubber bands, so only send on taut, change
            // or every few ticks
            if (sent == null) Glide.grip(plugin, player, GLIDE_ID);
            if (sent == null || ++sinceSent >= PLAYER_PULL_EVERY_TICKS || sent.distanceSquared(pull) > 0.09) {
                player.setVelocity(pull);
                sent = pull.clone();
                sinceSent = 0;
            }
        }

        private void pullMob(Vector pull) {
            Vector slowdown = null;
            for (Block block : stickyIn(victim.getBoundingBox().expand(-0.001))) {
                // vanilla multipliers; web is strongest and wins
                if (block.getType() == Material.COBWEB) {
                    slowdown = victim.hasPotionEffect(PotionEffectType.WEAVING)
                            ? new Vector(0.5, 0.25, 0.5) : new Vector(0.25, 0.05, 0.25);
                    break;
                }
                slowdown = block.getType() == Material.SWEET_BERRY_BUSH
                        ? new Vector(0.8, 0.75, 0.8) : new Vector(0.9, 1.5, 0.9);
            }
            if (slowdown != null) {
                if (pull.length() > STUCK_MOB_SPEED) pull.normalize().multiply(STUCK_MOB_SPEED);
                pull.divide(slowdown);
            }
            victim.setVelocity(pull);
        }

        /** Restores ground friction. */
        private void loosen() {
            if (sent != null && victim instanceof Player player) Glide.stop(plugin, player, GLIDE_ID);
            sent = null;
        }

        /** Shows nearby sticky blocks as air to this player only. */
        private void hideSticky(Player player, Vector pull) {
            BoundingBox area = player.getBoundingBox()
                    .expand(2.0, 1.0, 2.0)
                    .expandDirectional(pull.clone().multiply(HIDE_LOOKAHEAD));
            BlockData air = Material.AIR.createBlockData();
            for (Block block : stickyIn(area)) {
                if (hidden.add(block)) player.sendBlockChange(block.getLocation(), air);
            }
            if (ticks % HIDE_RESEND_TICKS == 0) {
                for (Block block : hidden) player.sendBlockChange(block.getLocation(), air);
            }
        }

        /** Resends the real blocks. */
        private void restore() {
            if (victim instanceof Player player && player.isOnline()) {
                for (Block block : hidden) {
                    if (block.getWorld().equals(player.getWorld())) {
                        player.sendBlockChange(block.getLocation(), block.getBlockData());
                    }
                }
            }
            hidden.clear();
        }

        private List<Block> stickyIn(BoundingBox box) {
            World world = victim.getWorld();
            List<Block> found = new ArrayList<>();
            for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++) {
                for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++) {
                    for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                        Block block = world.getBlockAt(x, y, z);
                        if (STICKY.contains(block.getType())) found.add(block);
                    }
                }
            }
            return found;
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
            loosen();
            restore();
            if (!isCancelled()) cancel();
        }
    }
}