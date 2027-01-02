package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.damage.AbilityDamage;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.registry.Customs;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.Objects;

/** Legendary, any weapon: hits from behind do 2.5x damage. The mace and spear damage caps still apply. */
public final class Backstab extends WeaponEnchant {

    private static final double MULTIPLIER = 2.5;
    /** "Behind" is the 120 degrees at the victim's back: the cosine of 180 - 60 degrees. */
    private static final double BEHIND_DOT = -0.5;

    public Backstab(Customs customs) {
        super(customs, "backstab", "Backstab", EnchantRarity.LEGENDARY, 1);
    }

    @Override
    public Listener createListener(JavaPlugin plugin) {
        EnchantStorage storage = Objects.requireNonNull(
                plugin.getServer().getServicesManager().load(EnchantStorage.class));

        return new Listener() {
            // before the damage caps (HIGHEST), so they still limit the result
            @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
            public void onHit(EntityDamageByEntityEvent event) {
                if (!(event.getEntity() instanceof LivingEntity victim)) return;
                if (AbilityDamage.isAbilityDamage(victim)) return;

                EntityDamageEvent.DamageCause cause = event.getCause();
                if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                        && cause != EntityDamageEvent.DamageCause.PROJECTILE) return;
                Entity direct = event.getDamager();
                Player attacker = Hits.attacker(direct);
                if (attacker == null || attacker.equals(victim)) return;
                if (storage.level(Hits.weapon(direct), Backstab.this) == 0) return;

                // melee: where the attacker stands; projectile: where it is coming from
                Vector toSource = direct.equals(attacker)
                        ? attacker.getLocation().toVector().subtract(victim.getLocation().toVector())
                        : direct.getVelocity().multiply(-1);
                if (!isBehind(victim, toSource)) return;

                event.setDamage(event.getDamage() * MULTIPLIER);
                Location chest = victim.getLocation().add(0, victim.getHeight() * 0.6, 0);
                victim.getWorld().spawnParticle(Particle.CRIT, chest, 20, 0.3, 0.3, 0.3, 0.3);
                attacker.playSound(attacker.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.7f);
            }
        };
    }

    private static boolean isBehind(LivingEntity victim, Vector toSource) {
        Vector flat = toSource.setY(0);
        if (flat.lengthSquared() < 1.0E-6) return false;
        double yaw = Math.toRadians(victim.getLocation().getYaw()); // yaw only, so looking up or down doesn't matter
        Vector facing = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        return facing.dot(flat.normalize()) < BEHIND_DOT;
    }
}
