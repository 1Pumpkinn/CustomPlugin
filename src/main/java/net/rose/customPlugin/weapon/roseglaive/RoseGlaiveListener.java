package net.rose.customPlugin.weapon.roseglaive;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Offhand (F) with the Rose Glaive: the Thorn Sweep, a wide horizontal swing (right to left, 200 degrees) that
 * releases a crescent of crimson thorns. Everything the crescent passes through takes 3 hearts of true damage (players
 * and mobs, once each). The passive gives a melee hit a chance to root the target in the ground.
 */
public final class RoseGlaiveListener extends AbilityListener<RoseGlaive> {

    // --- Thorn Sweep ---
    private static final String SWEEP_ID = "thorn_sweep";
    private static final long SWEEP_COOLDOWN_MS = 25_000;
    private static final double DAMAGE = 6.0;                // 3 hearts, true damage
    private static final double REACH = 4.5;                 // how far the crescent reaches
    private static final double INNER = 1.2;                 // the thorns start this far from the player
    private static final double HALF_ARC = Math.toRadians(100); // 200 degrees in total
    private static final int SWEEP_TICKS = 6;                // the swing takes this long
    private static final double VERTICAL_REACH = 1.6;        // above and below chest height
    private static final double KNOCKBACK = 0.45;

    // --- Passive ---
    private static final double ROOT_CHANCE = 0.25;
    private static final int ROOT_TICKS = 40;                // 2s

    private static final Particle.DustOptions THORN_RED = new Particle.DustOptions(Color.fromRGB(0xA3, 0x16, 0x2D), 1.3f);
    private static final Particle.DustOptions THORN_DARK = new Particle.DustOptions(Color.fromRGB(0x5A, 0x0A, 0x16), 1.0f);
    private static final BlockData THORN_BLOCK = Material.CRIMSON_ROOTS.createBlockData();

    private final DeathMessages deaths;
    private final RootEffect root;

    public RoseGlaiveListener(WeaponContext context, RoseGlaive glaive, RootEffect root) {
        super(context, glaive);
        this.deaths = context.deaths();
        this.root = root;
    }

    // ----------------------------------------------------------------- Passive

    /** MONITOR, so only a hit that really landed can root. The sweep's own true damage must not roll for a root. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (TrueDamage.isTrueDamage(event.getEntity())) return; // an ability's damage, not a stab
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, event.getEntity())) return;
        if (ThreadLocalRandom.current().nextDouble() >= ROOT_CHANCE) return;

        root.root((LivingEntity) event.getEntity(), ROOT_TICKS);
    }

    /** Dead entities are freed and forgotten (a mob that dies would otherwise keep its immunity entry). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        root.clear(event.getEntity());
    }

    @Override
    protected void onPlayerQuit(Player player) {
        root.clear(player);
    }

    // ------------------------------------------------------------- Thorn Sweep

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, SWEEP_ID)) return; // the boss bar already shows the time left

        startCooldown(player, SWEEP_ID, "Thorn Sweep", BossBar.Color.RED, SWEEP_COOLDOWN_MS);
        player.swingMainHand();
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_TRIDENT_THROW, 1f, 0.7f);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1f, 0.6f);
        sweep(player);
    }

    /**
     * The blade sweeps from the player's right (+100 degrees) to their left (-100 degrees) in {@link #SWEEP_TICKS}.
     * Each tick it draws a line of thorns along the blade and leaves the crescent's outer edge behind it, and
     * everything the blade has passed (not yet hit) takes the damage.
     */
    private void sweep(Player player) {
        Location start = player.getLocation();
        double yaw = Math.toRadians(start.getYaw());
        // Minecraft: yaw 0 faces +Z, and the player's right is -X.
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

    /**
     * The blade's line of thorns, plus the crescent for the angle the blade just covered: a thick outer edge and two
     * inner bands, so the whole swing leaves a dense cloud of crimson thorns behind it.
     */
    private void draw(Location origin, Vector forward, Vector right, double from, double to) {
        World world = origin.getWorld();

        // The blade itself: a dense line from the player out to the tip, thicker towards the tip.
        Vector blade = direction(forward, right, to);
        for (double r = INNER; r <= REACH; r += 0.25) {
            Location at = origin.clone().add(blade.clone().multiply(r));
            boolean tip = r > REACH - 1.5;
            world.spawnParticle(Particle.DUST, at, tip ? 5 : 3, 0.12, 0.3, 0.12, 0.0, tip ? THORN_RED : THORN_DARK);
            if (tip) world.spawnParticle(Particle.BLOCK, at, 2, 0.15, 0.3, 0.15, 0.0, THORN_BLOCK);
        }

        // The crescent: an outer edge that bulges a little at the middle of the swing, and two inner bands.
        int steps = 8;
        double[] bands = {1.0, 0.82, 0.64};
        for (int i = 0; i < steps; i++) {
            double a = from + (to - from) * i / steps;
            double bulge = 1.0 + 0.12 * Math.cos(a / HALF_ARC * Math.PI / 2);
            Vector dir = direction(forward, right, a);
            for (int band = 0; band < bands.length; band++) {
                Location edge = origin.clone().add(dir.clone().multiply(REACH * bulge * bands[band]));
                int dust = band == 0 ? 7 : 4;
                world.spawnParticle(Particle.DUST, edge, dust, 0.25, 0.5, 0.25, 0.0, band == 2 ? THORN_DARK : THORN_RED);
                world.spawnParticle(Particle.BLOCK, edge, band == 0 ? 3 : 1, 0.2, 0.45, 0.2, 0.0, THORN_BLOCK);
                if (band == 0) {
                    world.spawnParticle(Particle.CRIMSON_SPORE, edge, 3, 0.3, 0.5, 0.3, 0.0);
                    world.spawnParticle(Particle.DUST, edge, 3, 0.35, 0.7, 0.35, 0.0, THORN_DARK);
                }
            }
        }
        if (to <= 0 && from > 0) {
            // Halfway round: one sweep slash straight ahead.
            world.spawnParticle(Particle.SWEEP_ATTACK, origin.clone().add(forward.clone().multiply(REACH * 0.7)), 1, 0, 0, 0, 0);
        }
    }

    /** Damages everything the blade has swept past (angle at or beyond {@code angle}) that has not been hit yet. */
    private void strike(Player caster, Location origin, Vector forward, Vector right, double angle, Set<UUID> hit) {
        World world = origin.getWorld();

        for (LivingEntity entity : origin.getNearbyLivingEntities(REACH + 1.0, VERTICAL_REACH, REACH + 1.0)) {
            if (hit.contains(entity.getUniqueId())) continue;
            if (!Targets.isValidTarget(caster, entity)) continue;

            Location middle = entity.getLocation().add(0, entity.getHeight() / 2, 0);
            Vector flat = middle.toVector().subtract(origin.toVector());
            flat.setY(0);
            double distance = flat.length();
            if (distance > REACH + entity.getWidth() / 2) continue;

            double entityAngle = distance < 0.01 ? angle : Math.atan2(flat.dot(right), flat.dot(forward));
            if (entityAngle > HALF_ARC || entityAngle < angle) continue; // outside the arc, or not swept yet

            // Thorns don't go through walls.
            Vector toEntity = middle.toVector().subtract(origin.toVector());
            double length = toEntity.length();
            if (length > 0.01 && world.rayTraceBlocks(origin, toEntity.normalize(), length, FluidCollisionMode.NEVER, true) != null) continue;

            hit.add(entity.getUniqueId());
            deaths.mark(entity, caster, weapon.key().getKey());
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
