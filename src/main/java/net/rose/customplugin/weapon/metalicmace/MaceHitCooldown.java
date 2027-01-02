package net.rose.customplugin.weapon.metalicmace;

import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.feature.forge.ForgeModule;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * All maces share a 15s hit cooldown (hotbar overlay only) and deal no damage during it. Reduced Time shortens it,
 * and a Limitless mace neither starts it nor is blocked by it.
 */
public final class MaceHitCooldown implements Listener {

    private static final long HIT_COOLDOWN_MS = 15_000;

    /** Ability damage also reports as ENTITY_ATTACK but must be ignored. */
    private static boolean isAbilityDamage(EntityDamageByEntityEvent event) {
        return TrueDamage.isTrueDamage(event.getEntity());
    }

    private final ForgeModule forge;

    public MaceHitCooldown(ForgeModule forge) {
        this.forge = forge;
    }

    private long cooldownMs(Player player) {
        return forge.maceCooldownMs(player.getInventory().getItemInMainHand(), HIT_COOLDOWN_MS);
    }

    private static boolean holdsMace(Player player) {
        return player.getInventory().getItemInMainHand().getType() == Material.MACE;
    }

    /** No damage while on cooldown. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMaceAttack(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (isAbilityDamage(event)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!holdsMace(attacker) || !attacker.hasCooldown(Material.MACE)) return;
        if (cooldownMs(attacker) == 0) return; // Limitless

        event.setCancelled(true);
    }

    /** Hitting anything starts the cooldown. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMaceHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (isAbilityDamage(event)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (event.getEntity().equals(attacker)) return;
        if (!holdsMace(attacker) || attacker.hasCooldown(Material.MACE)) return;

        long cooldownMs = cooldownMs(attacker);
        if (cooldownMs > 0) attacker.setCooldown(Material.MACE, (int) (cooldownMs / 50));
    }
}
