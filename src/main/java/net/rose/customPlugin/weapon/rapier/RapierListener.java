package net.rose.customPlugin.weapon.rapier;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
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
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Offhand (F) with the Rapier: Flurry. The user stabs three times in quick succession, one stab every 3 ticks. Each
 * stab hits whoever is in front of the crosshair at that moment (player or mob, stopped by walls) for 1 heart of
 * true damage (3 hearts in total, plus a {@value #DOUBLE_HIT_PERCENT}% chance per stab to hit twice), so turning mid-flurry follows the target and a target that steps out of reach just takes fewer stabs.
 * The cooldown starts when the flurry does. Switching weapons, dying, dropping the rapier or leaving ends it.
 */
public final class RapierListener extends AbilityListener<Rapier> {

    private static final String FLURRY_ID = "rapier_flurry";
    private static final long FLURRY_COOLDOWN_MS = 20_000;

    private static final int STABS = 3;
    private static final long STAB_INTERVAL_TICKS = 3;

    /** How far the blade reaches, and how wide the ray that finds a target is. */
    private static final double REACH = 4.0;
    private static final double RAY_SIZE = 0.5;

    private static final double DAMAGE = 2.0; // 1 heart per stab, 3 stabs = 3 hearts
    private static final int DOUBLE_HIT_PERCENT = 5;
    private static final long DOUBLE_HIT_DELAY_TICKS = 4;

    private final DeathMessages deaths;
    /** The flurry each player is in the middle of. Cleared when it ends, and on quit, death and drop. */
    private final Map<UUID, BukkitRunnable> flurries = new HashMap<>();

    public RapierListener(WeaponContext context, Rapier rapier) {
        super(context, rapier);
        this.deaths = context.deaths();
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, FLURRY_ID)) return; // the boss bar already shows the time left
        if (flurries.containsKey(player.getUniqueId())) return;

        startCooldown(player, FLURRY_ID, "Flurry", BossBar.Color.RED, FLURRY_COOLDOWN_MS);

        UUID id = player.getUniqueId();
        BukkitRunnable flurry = new BukkitRunnable() {
            int stabs = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead()
                        || !weapon.isWeapon(player.getInventory().getItemInMainHand())) {
                    end(id);
                    return;
                }
                stab(player, stabs);
                if (++stabs >= STABS) end(id);
            }
        };
        flurries.put(id, flurry);
        flurry.runTaskTimer(plugin, 0L, STAB_INTERVAL_TICKS);
    }

    private void end(UUID id) {
        BukkitRunnable flurry = flurries.remove(id);
        if (flurry != null) flurry.cancel();
    }

    private void stab(Player player, int index) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();

        player.swingMainHand();

        LivingEntity target = Aim.lookedAt(player, REACH, RAY_SIZE);
        boolean hit = target != null && Targets.isValidTarget(player, target);

        // The thrust: a short line of sparks in front of the blade, longer the further the target is.
        double length = hit ? Math.min(REACH, eye.distance(target.getLocation().add(0, target.getHeight() / 2, 0))) : REACH * 0.75;
        Location from = eye.clone().add(direction.clone().multiply(0.8)).add(0, -0.3, 0);
        for (double d = 0; d < length - 0.8; d += 0.4) {
            world.spawnParticle(Particle.CRIT, from.clone().add(direction.clone().multiply(d)), 1, 0.02, 0.02, 0.02, 0);
        }
        // Each stab a little higher pitched than the last.
        float pitch = 1.5f + index * 0.1f;
        world.playSound(eye, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5f, pitch + 0.3f);

        if (!hit) return;

        Location chest = target.getLocation().add(0, target.getHeight() / 2, 0);
        world.spawnParticle(Particle.CRIT, chest, 6, 0.2, 0.2, 0.2, 0.2);
        world.playSound(chest, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.6f, pitch);

        deaths.mark(target, player, DeathMessages.RAPIER);
        TrueDamage.of(DAMAGE).attacker(player).type(DamageType.PLAYER_ATTACK).apply(target);
        if (ThreadLocalRandom.current().nextInt(100) < DOUBLE_HIT_PERCENT) doubleHit(player, target, DAMAGE);
    }

    /**
     * Normal swings: a {@value #DOUBLE_HIT_PERCENT}% chance to hit twice, the second hit dealing as much as the first
     * (true damage, so it lands through the invulnerability frames). Ability stabs and other true damage don't count.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (TrueDamage.isTrueDamage(victim)) return;
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, victim)) return;
        if (ThreadLocalRandom.current().nextInt(100) >= DOUBLE_HIT_PERCENT) return;

        deaths.mark(victim, attacker, DeathMessages.RAPIER);
        doubleHit(attacker, victim, event.getFinalDamage());
    }

    /**
     * The second hit of a double hit: lands {@value #DOUBLE_HIT_DELAY_TICKS} ticks after the first so it is seen and
     * heard as its own hit, with a burst of sparks, a sweep, a sound and an action bar "Double Hit!" for the attacker.
     */
    private void doubleHit(Player attacker, LivingEntity victim, double damage) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!victim.isValid() || victim.isDead() || !attacker.isOnline()) return;
            deaths.mark(victim, attacker, DeathMessages.RAPIER);
            if (!TrueDamage.of(damage).attacker(attacker).type(DamageType.PLAYER_ATTACK).apply(victim)) return;

            World world = victim.getWorld();
            Location chest = victim.getLocation().add(0, victim.getHeight() / 2, 0);
            world.spawnParticle(Particle.CRIT, chest, 25, 0.3, 0.4, 0.3, 0.4);
            world.spawnParticle(Particle.ENCHANTED_HIT, chest, 20, 0.3, 0.4, 0.3, 0.3);
            world.spawnParticle(Particle.SWEEP_ATTACK, chest, 1, 0, 0, 0, 0);
            world.playSound(chest, Sound.ENTITY_PLAYER_ATTACK_STRONG, 1.0f, 1.6f);
            world.playSound(chest, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.9f);
            attacker.sendActionBar(Component.text("Double Hit!", Rapier.COLOR));
        }, DOUBLE_HIT_DELAY_TICKS);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        end(player.getUniqueId());
    }

    @Override
    protected void onPlayerDeath(Player player) {
        end(player.getUniqueId());
    }

    @Override
    protected void onPlayerQuit(Player player) {
        end(player.getUniqueId());
    }
}
