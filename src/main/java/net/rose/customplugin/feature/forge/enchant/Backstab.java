package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.damage.AbilityDamage;
import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.Objects;

/** Legendary, swords, axes and maces: melee hits from behind do 2.5x damage. The mace damage cap still applies. */
public final class Backstab extends CustomEnchant {

    private static final double MULTIPLIER = 2.5;
    /** "Behind" is the 120 degrees at the victim's back: the cosine of 180 - 60 degrees. */
    private static final double BEHIND_DOT = -0.5;

    public Backstab() {
        super("backstab", "Backstab", EnchantRarity.LEGENDARY, 1,
                EnchantTarget.SWORD, EnchantTarget.AXE, EnchantTarget.MACE);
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

                if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
                if (!(event.getDamager() instanceof Player attacker) || attacker.equals(victim)) return;
                // canEnchant: bows and other items forged before the limit keep the line but no longer backstab
                ItemStack weapon = attacker.getInventory().getItemInMainHand();
                if (storage.level(weapon, Backstab.this) == 0 || !canEnchant(weapon)) return;

                Vector toSource = attacker.getLocation().toVector().subtract(victim.getLocation().toVector());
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
