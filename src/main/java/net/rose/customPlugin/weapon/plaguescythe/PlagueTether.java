package net.rose.customPlugin.weapon.plaguescythe;

import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.motion.Glide;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Plague Scythe's tether: the player or mob the owner is looking at is bound to them for {@link #DURATION_TICKS}.
 * They are pulled back (by velocity only, never teleported) whenever they get further than {@link #LEASH} blocks from
 * the owner, however far away they end up (an ender pearl, a big knockback...), and are poisoned for the whole time.
 * They are moved by velocity, so normal collision applies and they can't be dragged into the ground or through walls.
 * Cobwebs (and sweet berry bushes, powder snow) don't hold a pulled player: a player's movement is worked out by their
 * own client, so while the pull is on, that client alone is told the blocks around them are air. No block in the world
 * is changed and everyone else still sees them. A mob is moved by the server, so its pull is scaled up to make up for
 * the slowdown instead. Mobs that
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
    private static final int PLAYER_PULL_EVERY_TICKS = 3;    // a player is re-sent this often, not every tick
    private static final String GLIDE_ID = "plague_tether";
    private static final int LINE_EVERY_TICKS = 5;
    private static final double LINE_SPACING = 1.0;
    private static final int POISON_INTERVAL_TICKS = 25;     // Poison I: 1 health every 25 ticks
    private static final double POISON_DAMAGE = 1.0;
    // The server still slows its own copy of a player in a web, and rejects a move that differs too much from it
    // ("moved wrongly"), so the pull is kept this slow while they are really inside one.
    private static final double STUCK_PLAYER_SPEED = 0.25;   // blocks per tick
    private static final double STUCK_MOB_SPEED = 0.4;       // blocks per tick
    private static final double HIDE_LOOKAHEAD = 4.0;        // ticks of pull ahead that are hidden too (covers ping)
    private static final int HIDE_RESEND_TICKS = 5;          // in case the client was sent the real block again
    private static final int RESTORE_AFTER_TICKS = 10;       // without a pull, before the player sees the blocks again
    /** Blocks that slow whatever is inside them. */
    private static final Set<Material> STICKY = Set.of(Material.COBWEB, Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW);

    private final JavaPlugin plugin;
    private final Map<UUID, Tether> tethers = new HashMap<>(); // owner -> tether

    public PlagueTether(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Tethers the valid player or mob under the owner's crosshair. False (nothing happens) if there is none. */
    public boolean start(Player owner) {
        LivingEntity victim = Aim.crosshairTarget(owner, AIM_RANGE, AIM_RAY_SIZE);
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
        private final Set<Block> hidden = new HashSet<>(); // sticky blocks the tethered player currently sees as air
        private int slackTicks = 0;
        private Vector sent;          // the pull the tethered player was last given, null while the tether is slack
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
            // Setting this every tick rubber bands. Send it when the tether goes taut, when the pull changes, and
            // otherwise only every few ticks.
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
                // Vanilla's movement multipliers. The web is the strongest, so it wins over the others.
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

        /** The tether is no longer pulling: the tethered player gets their ground friction back. */
        private void loosen() {
            if (sent != null && victim instanceof Player player) Glide.stop(plugin, player, GLIDE_ID);
            sent = null;
        }

        /** Shows the player air in place of the sticky blocks around them and ahead of them, on their screen only. */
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

        /** Sends the player what is really there again. */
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