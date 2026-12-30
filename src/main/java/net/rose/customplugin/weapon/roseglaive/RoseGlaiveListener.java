package net.rose.customplugin.weapon.roseglaive;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * <ul>
 *   <li>F: Thorn Sweep, a 120 degree crescent dealing 1 heart of true damage.</li>
 *   <li>Passive: melee hits can root.</li>
 *   <li>Passive: Thorns III effect for the holder, without extra durability cost.</li>
 * </ul>
 */
public final class RoseGlaiveListener extends AbilityListener<RoseGlaive> {

    private static final String SWEEP_ID = "thorn_sweep";
    private static final long SWEEP_COOLDOWN_MS = 25_000;
    private static final double DAMAGE = 2.0;                // 1 heart, true damage
    private static final double REACH = 3.0;                 // crescent reach
    private static final double INNER = 1.2;                 // thorns start distance
    private static final double HALF_ARC = Math.toRadians(60);  // 120 degrees total
    private static final int SWEEP_TICKS = 4;                // swing duration
    private static final double VERTICAL_REACH = 1.6;        // above and below chest
    private static final double KNOCKBACK = 0.45;

    // vanilla Thorns III values
    private static final double THORNS_CHANCE = 0.45;
    private static final int THORNS_MIN_DAMAGE = 1;
    private static final int THORNS_MAX_DAMAGE = 4;

    private static final double ROOT_CHANCE = 0.25;
    private static final int ROOT_TICKS = 40;                // 2s

    private static final Particle.DustOptions THORN_RED = new Particle.DustOptions(Color.fromRGB(0xA3, 0x16, 0x2D), 1.3f);
    private static final Particle.DustOptions THORN_DARK = new Particle.DustOptions(Color.fromRGB(0x5A, 0x0A, 0x16), 1.0f);
    private static final BlockData THORN_BLOCK = Material.CRIMSON_ROOTS.createBlockData();

    private final RootEffect root;

    public RoseGlaiveListener(WeaponContext context, RoseGlaive glaive, RootEffect root) {
        super(context, glaive);
        this.root = root;
    }

    /** Only landed melee hits can root. */
    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        if (ThreadLocalRandom.current().nextDouble() >= ROOT_CHANCE) return;

        root.root(victim, ROOT_TICKS);
    }

    /** Passive thorns on melee or projectile hits. Uses THORNS cause so it can't chain. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHolderHurt(EntityDamageByEntityEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK
                && cause != EntityDamageEvent.DamageCause.PROJECTILE) return;
        if (!(event.getEntity() instanceof Player holder) || !wields(holder)) return;
        if (TrueDamage.isTrueDamage(holder) || event.getFinalDamage() <= 0) return; // abilities and blocked hits

        Object source = event.getDamager() instanceof Projectile projectile ? projectile.getShooter() : event.getDamager();
        if (!(source instanceof LivingEntity attacker) || !Targets.canTarget(holder, attacker)) return;
        if (ThreadLocalRandom.current().nextDouble() >= THORNS_CHANCE) return;

        int damage = ThreadLocalRandom.current().nextInt(THORNS_MIN_DAMAGE, THORNS_MAX_DAMAGE + 1);
        // next tick, not inside their attack
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!attacker.isValid() || attacker.isDead() || !holder.isOnline()) return;
            markDeath(attacker, holder);
            attacker.damage(damage, DamageSource.builder(DamageType.THORNS)
                    .withCausingEntity(holder).withDirectEntity(holder).build());
            attacker.getWorld().playSound(attacker.getLocation(), Sound.ENCHANT_THORNS_HIT, 1f, 1f);
        });
    }

    /** Clears dead entities. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        root.clear(event.getEntity());
    }

    @Override
    protected void onPlayerQuit(Player player) {
        root.clear(player);
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (onCooldown(player, SWEEP_ID)) return; // boss bar shows time left

        startCooldown(player, SWEEP_ID, "Thorn Sweep", SWEEP_COOLDOWN_MS);
        player.swingMainHand();
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_TRIDENT_THROW, 1f, 0.7f);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1f, 0.6f);
        sweep(player);
    }

    /** Sweeps right to left over {@link #SWEEP_TICKS}, damaging what the blade passes. */
    private void sweep(Player player) {
        Location start = player.getLocation();
        double yaw = Math.toRadians(start.getYaw());
        // yaw 0 faces +Z, player's right is -X
        Vector forward = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));

        new BukkitRunnable() {
            private int tick = 0;
            private double previous = HALF_ARC;
            private final Set<UUID> hit = new HashSet<>();

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || tick >= SWEEP_TICKS) {
                    cancel();
                    return;
                }

                tick++;
                double angle = HALF_ARC - (2 * HALF_ARC) * tick / SWEEP_TICKS; // right to left
                Location origin = player.getLocation().add(0, 1.0, 0);

                draw(origin, forward, right, previous, angle);
                strike(player, origin, forward, right, angle, hit);
                previous = angle;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static Vector direction(Vector forward, Vector right, double angle) {
        return forward.clone().multiply(Math.cos(angle)).add(right.clone().multiply(Math.sin(angle)));
    }

    /** Draws the blade line and crescent. */
    private void draw(Location origin, Vector forward, Vector right, double from, double to) {
        World world = origin.getWorld();

        // blade, thicker at the tip
        Vector blade = direction(forward, right, to);
        for (double r = INNER; r <= REACH; r += 0.25) {
            Location at = origin.clone().add(blade.clone().multiply(r));
            boolean tip = r > REACH - 1.5;
            world.spawnParticle(Particle.DUST, at, tip ? 5 : 3, 0.12, 0.3, 0.12, 0.0, tip ? THORN_RED : THORN_DARK);
            if (tip) world.spawnParticle(Particle.BLOCK, at, 2, 0.15, 0.3, 0.15, 0.0, THORN_BLOCK);
        }

        // outer edge and inner band
        int steps = 5;
        double[] bands = {1.0, 0.75};
        for (int i = 0; i < steps; i++) {
            double a = from + (to - from) * i / steps;
            double bulge = 1.0 + 0.12 * Math.cos(a / HALF_ARC * Math.PI / 2);
            Vector dir = direction(forward, right, a);
            for (int band = 0; band < bands.length; band++) {
                Location edge = origin.clone().add(dir.clone().multiply(REACH * bulge * bands[band]));
                int dust = band == 0 ? 7 : 4;
                world.spawnParticle(Particle.DUST, edge, dust, 0.25, 0.5, 0.25, 0.0, band == 1 ? THORN_DARK : THORN_RED);
                world.spawnParticle(Particle.BLOCK, edge, band == 0 ? 3 : 1, 0.2, 0.45, 0.2, 0.0, THORN_BLOCK);
                if (band == 0) {
                    world.spawnParticle(Particle.CRIMSON_SPORE, edge, 3, 0.3, 0.5, 0.3, 0.0);
                    world.spawnParticle(Particle.DUST, edge, 3, 0.35, 0.7, 0.35, 0.0, THORN_DARK);
                }
            }
        }
    }

    /** Damages unhit targets the blade has passed. */
    private void strike(Player caster, Location origin, Vector forward, Vector right, double angle, Set<UUID> hit) {
        World world = origin.getWorld();

        for (LivingEntity entity : origin.getNearbyLivingEntities(REACH + 1.0, VERTICAL_REACH, REACH + 1.0)) {
            if (hit.contains(entity.getUniqueId())) continue;
            if (!Targets.canTarget(caster, entity)) continue;

            Location middle = entity.getLocation().add(0, entity.getHeight() / 2, 0);
            Vector flat = middle.toVector().subtract(origin.toVector());
            flat.setY(0);
            double distance = flat.length();
            if (distance > REACH + entity.getWidth() / 2) continue;

            double entityAngle = distance < 0.01 ? angle : Math.atan2(flat.dot(right), flat.dot(forward));
            if (entityAngle > HALF_ARC || entityAngle < angle) continue; // outside arc or not reached yet

            // not through walls
            Vector toEntity = middle.toVector().subtract(origin.toVector());
            double length = toEntity.length();
            if (length > 0.01 && world.rayTraceBlocks(origin, toEntity.normalize(), length, FluidCollisionMode.NEVER, true) != null) continue;

            hit.add(entity.getUniqueId());
            markDeath(entity, caster);
            if (!TrueDamage.of(DAMAGE).attacker(caster).type(DamageType.PLAYER_ATTACK).apply(entity)) continue;

            Vector push = flat.lengthSquared() > 0.0001 ? flat.normalize() : forward.clone();
            entity.setVelocity(entity.getVelocity().add(push.multiply(KNOCKBACK).setY(0.2)));

            world.spawnParticle(Particle.DUST, middle, 18, 0.3, 0.4, 0.3, 0.0, THORN_RED);
            world.spawnParticle(Particle.BLOCK, middle, 12, 0.3, 0.4, 0.3, 0.0, THORN_BLOCK);
            world.playSound(entity.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.8f);
            world.playSound(entity.getLocation(), Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1f, 0.9f);
        }
    }
}
