package net.rose.customPlugin.weapon.energyblade;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.MainHand;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.concurrent.ThreadLocalRandom;

/**
 * The Energy Blade.
 * <ul>
 *   <li>Passive: a hit has a {@value #ZAP_PERCENT}% chance to zap from the tip of the blade, dealing
 *       {@value #ZAP_HEARTS} heart of true damage on top of that hit.</li>
 *   <li>Offhand (F): a small light beam shoots out of the tip and deals {@value #BEAM_HEARTS} hearts of true damage
 *       to the first target it meets.</li>
 * </ul>
 */
public final class EnergyBladeListener extends AbilityListener<EnergyBlade> {

    // --- Light Beam ---
    private static final String BEAM_ID = "light_beam";
    private static final long BEAM_COOLDOWN_MS = 15_000;
    static final int BEAM_HEARTS = 2;
    private static final double BEAM_DAMAGE = BEAM_HEARTS * 2.0;   // true damage
    private static final double BEAM_RANGE = 24;
    private static final double BEAM_WIDTH = 0.35;                 // how fat the ray is when looking for a target
    private static final double BEAM_STEP = 0.3;                   // distance between particles

    // --- Passive: Zap ---
    static final int ZAP_PERCENT = 15;
    private static final double ZAP_CHANCE = ZAP_PERCENT / 100.0;
    static final int ZAP_HEARTS = 1;
    private static final double ZAP_DAMAGE = ZAP_HEARTS * 2.0;     // true damage, dealt on top of the hit
    private static final double ZAP_JITTER = 0.12;                 // how far the bolt wobbles off a straight line

    private static final Particle.DustOptions BEAM_CORE = new Particle.DustOptions(Color.fromRGB(0xE8, 0xFB, 0xFF), 0.8f);
    private static final Particle.DustOptions BEAM_EDGE = new Particle.DustOptions(Color.fromRGB(0x5C, 0xC8, 0xFF), 1.0f);

    private final DeathMessages deaths;

    public EnergyBladeListener(WeaponContext context, EnergyBlade blade) {
        super(context, blade);
        this.deaths = context.deaths();
    }

    // ----------------------------------------------------------------- Passive

    /**
     * MONITOR, so only a hit that really landed can zap. Only a plain melee hit rolls: not a sweep, and not the
     * beam's or the zap's own true damage.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (TrueDamage.isTrueDamage(event.getEntity())) return; // an ability's damage, not a swing
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, event.getEntity())) return;
        if (ThreadLocalRandom.current().nextDouble() >= ZAP_CHANCE) return;

        LivingEntity victim = (LivingEntity) event.getEntity();
        deaths.mark(victim, attacker, DeathMessages.ENERGY_BLADE);
        if (TrueDamage.of(ZAP_DAMAGE).attacker(attacker).type(DamageType.MAGIC).apply(victim)) {
            zapEffect(attacker, victim);
        }
    }

    /** A bolt that jumps from the tip of the blade to the victim, with a crackle at both ends. */
    private void zapEffect(Player attacker, LivingEntity victim) {
        World world = victim.getWorld();
        Location tip = tip(attacker);
        Location chest = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
        Vector path = chest.toVector().subtract(tip.toVector());
        double length = path.length();
        if (length < 0.01) return;
        Vector step = path.clone().multiply(1.0 / length);

        ThreadLocalRandom random = ThreadLocalRandom.current();
        int points = Math.max(3, (int) (length / 0.25));
        for (int i = 0; i <= points; i++) {
            double along = length * i / points;
            // The two ends stay put; the points between them wobble. nextDouble(-0, 0) throws, so skip it.
            boolean end = i == 0 || i == points;
            world.spawnParticle(Particle.ELECTRIC_SPARK,
                    tip.getX() + step.getX() * along + (end ? 0 : random.nextDouble(-ZAP_JITTER, ZAP_JITTER)),
                    tip.getY() + step.getY() * along + (end ? 0 : random.nextDouble(-ZAP_JITTER, ZAP_JITTER)),
                    tip.getZ() + step.getZ() * along + (end ? 0 : random.nextDouble(-ZAP_JITTER, ZAP_JITTER)),
                    1, 0, 0, 0, 0);
        }
        world.spawnParticle(Particle.ELECTRIC_SPARK, tip, 10, 0.12, 0.12, 0.12, 0.25);
        world.spawnParticle(Particle.DUST, chest, 8, 0.25, 0.3, 0.25, 0, BEAM_CORE);
        world.playSound(tip, Sound.ITEM_TRIDENT_THUNDER, 0.5f, 1.9f);
    }

    // -------------------------------------------------------------- Light Beam

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, BEAM_ID)) return; // the boss bar already shows the time left

        startCooldown(player, BEAM_ID, "Light Beam", BossBar.Color.BLUE, BEAM_COOLDOWN_MS);
        player.swingMainHand();
        fire(player);
    }

    private void fire(Player player) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection().normalize();

        // The beam stops at the first wall...
        double reach = BEAM_RANGE;
        RayTraceResult wall = world.rayTraceBlocks(eye, direction, BEAM_RANGE, FluidCollisionMode.NEVER, true);
        if (wall != null) reach = wall.getHitPosition().distance(eye.toVector());

        // ...or at the first target in front of it.
        LivingEntity target = Aim.firstTarget(player, eye, direction, reach, BEAM_WIDTH);
        Vector end = eye.toVector().add(direction.clone().multiply(reach));
        if (target != null) {
            RayTraceResult hit = target.getBoundingBox().rayTrace(eye.toVector(), direction, reach);
            end = hit != null ? hit.getHitPosition()
                    : target.getLocation().add(0, target.getHeight() * 0.5, 0).toVector();
        }

        world.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 2.0f);
        world.playSound(player.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 1.6f);
        drawBeam(world, tip(player).toVector(), end);

        if (target == null) return;
        deaths.mark(target, player, DeathMessages.ENERGY_BLADE);
        boolean hurt = TrueDamage.of(BEAM_DAMAGE).attacker(player).type(DamageType.MAGIC)
                .blockableByShield(direction).apply(target);
        Location impact = end.toLocation(world);
        world.spawnParticle(Particle.ELECTRIC_SPARK, impact, hurt ? 14 : 6, 0.2, 0.2, 0.2, 0.2);
        world.spawnParticle(Particle.END_ROD, impact, hurt ? 6 : 2, 0.1, 0.1, 0.1, 0.05);
        if (hurt) world.playSound(impact, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.8f, 1.5f);
    }

    private void drawBeam(World world, Vector from, Vector to) {
        Vector path = to.clone().subtract(from);
        double length = path.length();
        if (length < 0.01) return;
        Vector step = path.clone().multiply(BEAM_STEP / length);

        Vector point = from.clone();
        int steps = (int) (length / BEAM_STEP);
        for (int i = 0; i <= steps; i++) {
            world.spawnParticle(Particle.DUST, point.getX(), point.getY(), point.getZ(), 1, 0, 0, 0, 0, BEAM_CORE);
            world.spawnParticle(Particle.DUST, point.getX(), point.getY(), point.getZ(), 2, 0.04, 0.04, 0.04, 0, BEAM_EDGE);
            if (i % 4 == 0) world.spawnParticle(Particle.END_ROD, point.getX(), point.getY(), point.getZ(), 1, 0, 0, 0, 0);
            point.add(step);
        }
    }

    // ------------------------------------------------------------------- Tip

    /**
     * About where the point of the blade is: just ahead of the eyes, a little to the side of the hand holding it and
     * a little below eye level.
     */
    private static Location tip(Player player) {
        Location eye = player.getEyeLocation();
        Vector forward = eye.getDirection().normalize();
        double yaw = Math.toRadians(eye.getYaw());
        // Minecraft: yaw 0 faces +Z, and the player's right is -X.
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        double side = player.getMainHand() == MainHand.LEFT ? -0.3 : 0.3;
        return eye.clone().add(forward.multiply(1.6)).add(right.multiply(side)).add(0, -0.25, 0);
    }
}