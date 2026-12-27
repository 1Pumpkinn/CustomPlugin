package net.rose.customPlugin.weapon.metalicmace;

import net.rose.customPlugin.api.damage.TrueDamage;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

/**
 * Hitting anything with ANY mace (vanilla, Metalic, Gravestone) puts the mace on a 15s cooldown (hotbar overlay only,
 * no boss bar), and while it is on cooldown it can't hurt anything. The cooldown is per item type, so every mace
 * shares it.
 */
public final class MaceHitCooldown implements Listener {

    private static final long HIT_COOLDOWN_MS = 15_000;

    /**
     * Ability damage (the Gravestone slam, the gravestone itself...) is dealt as true damage with the player as the
     * attacker, which Bukkit reports as ENTITY_ATTACK. It is not a mace hit: it must not start the cooldown, and the
     * cooldown must not cancel it.
     */
    private static boolean isAbilityDamage(EntityDamageByEntityEvent event) {
        return TrueDamage.isTrueDamage(event.getEntity());
    }

    private static boolean holdsMace(Player player) {
        return player.getInventory().getItemInMainHand().getType() == Material.MACE;
    }

    /** While the mace is on its hit cooldown it can't hurt anything. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMaceAttack(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (isAbilityDamage(event)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!holdsMace(attacker) || !attacker.hasCooldown(Material.MACE)) return;

        event.setCancelled(true);
    }

    /** Hitting any player, mob or entity with a mace starts the cooldown. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMaceHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (isAbilityDamage(event)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (event.getEntity().equals(attacker)) return;
        if (!holdsMace(attacker) || attacker.hasCooldown(Material.MACE)) return;

        attacker.setCooldown(Material.MACE, (int) (HIT_COOLDOWN_MS / 50));
    }
}
