package net.rose.customPlugin.weapon.titanaxe;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Offhand (F) with the Titan Axe: the axe comes down where you are looking (the target you aim at, or the ground a
 * few blocks in front of you). A very small explosion goes off there, hurting everyone near it for 2.5 hearts of true
 * damage (players and mobs, never blocks), and the weight of the swing gives the user Slowness II.
 */
public final class TitanAxeListener extends AbilityListener<TitanAxe> {

    private static final String SLAM_ID = "titan_slam";
    private static final long SLAM_COOLDOWN_MS = 25_000;

    /** How far in front of the player the axe lands, and how wide the ray that finds a target is. */
    private static final double REACH = 4.0;
    private static final double RAY_SIZE = 0.8;
    /** The explosion is tiny: everyone within this many blocks of the impact (sideways, up and down). */
    private static final double BLAST_RADIUS = 2.0;
    private static final double BLAST_HEIGHT = 1.5;

    private static final double DAMAGE = 5.0; // 2.5 hearts
    private static final int SLOW_TICKS = 60; // 3s
    private static final int SLOW_AMPLIFIER = 1; // Slowness II

    private final DeathMessages deaths;

    public TitanAxeListener(WeaponContext context, TitanAxe axe) {
        super(context, axe);
        this.deaths = context.deaths();
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, SLAM_ID)) return; // the boss bar already shows the time left

        startCooldown(player, SLAM_ID, "Titan Slam", BossBar.Color.RED, SLAM_COOLDOWN_MS);
        player.swingMainHand();

        // The weight of the swing: slows the user, whether or not anything was hit. It is given first so nothing in
        // the explosion can stop it, and any weaker or shorter Slowness already on the player is replaced first.
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, SLOW_TICKS, SLOW_AMPLIFIER, false, true, true));

        Location impact = impactPoint(player);
        explode(player, impact);
    }

    /** Where the axe lands: on the target being looked at, else the ground in front of the player. */
    private Location impactPoint(Player player) {
        LivingEntity target = Aim.lookedAt(player, REACH, RAY_SIZE);
        if (target != null && Targets.isValidTarget(player, target)) {
            return target.getLocation().add(0, target.getHeight() / 2, 0);
        }

        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();

        RayTraceResult wall = world.rayTraceBlocks(eye, direction, REACH, FluidCollisionMode.NEVER, true);
        if (wall != null && wall.getHitPosition() != null) {
            Vector face = wall.getHitBlockFace() != null ? wall.getHitBlockFace().getDirection() : new Vector();
            return wall.getHitPosition().add(face.multiply(0.1)).toLocation(world);
        }

        // Open air in front: bring the point down onto the ground below it (a few blocks at most).
        Location air = eye.clone().add(direction.clone().multiply(REACH));
        RayTraceResult ground = world.rayTraceBlocks(air, new Vector(0, -1, 0), 3.0, FluidCollisionMode.NEVER, true);
        if (ground != null && ground.getHitPosition() != null) {
            return ground.getHitPosition().add(new Vector(0, 0.1, 0)).toLocation(world);
        }
        return air;
    }

    private void explode(Player caster, Location impact) {
        World world = impact.getWorld();

        // Visuals: a sweep arc where the axe comes down and one small puff, no real explosion (no block damage).
        world.spawnParticle(Particle.SWEEP_ATTACK, impact, 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.EXPLOSION, impact, 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.POOF, impact, 8, 0.3, 0.2, 0.3, 0.05);
        world.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.4f);
        world.playSound(impact, Sound.ITEM_MACE_SMASH_GROUND, 0.6f, 1.2f);

        for (LivingEntity entity : impact.getNearbyLivingEntities(BLAST_RADIUS, BLAST_HEIGHT, BLAST_RADIUS)) {
            if (!Targets.isValidTarget(caster, entity)) continue;
            deaths.mark(entity, caster, DeathMessages.TITAN_AXE);
            TrueDamage.of(DAMAGE).attacker(caster).type(DamageType.PLAYER_EXPLOSION).apply(entity);
        }
    }
}
