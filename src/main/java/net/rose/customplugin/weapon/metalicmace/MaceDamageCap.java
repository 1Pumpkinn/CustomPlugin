package net.rose.customplugin.weapon.metalicmace;

import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;

/**
 * Caps any mace hit at 5 hearts by zeroing reductions and setting base damage (method from
 * peroxide-dev/macedamagecap). Absorption hearts still soak it first.
 */
@SuppressWarnings("deprecation")
public final class MaceDamageCap implements Listener {

    /** 5 hearts. Can also apply to Uno Reverse reflect (MACE_REFLECT_CAPPED). */
    public static final double DAMAGE_CAP = 10.0;

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMaceHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (attacker.getInventory().getItemInMainHand().getType() != Material.MACE) return;

        // leave shield-blocked hits alone
        if (event.isApplicable(DamageModifier.BLOCKING) && event.getDamage(DamageModifier.BLOCKING) < 0) return;

        boolean hasAbsorption = event.isApplicable(DamageModifier.ABSORPTION);

        // damage before absorption (which is negative)
        double beforeAbsorption = event.getFinalDamage();
        if (hasAbsorption) beforeAbsorption -= event.getDamage(DamageModifier.ABSORPTION);
        // never raise damage
        if (beforeAbsorption <= DAMAGE_CAP) return;

        for (DamageModifier modifier : DamageModifier.values()) {
            if (modifier == DamageModifier.BASE || modifier == DamageModifier.ABSORPTION) continue;
            if (!event.isApplicable(modifier)) continue;
            try {
                event.setDamage(modifier, 0);
            } catch (UnsupportedOperationException ignored) {
                // modifier not changeable
            }
        }
        event.setDamage(DamageModifier.BASE, DAMAGE_CAP);

        // absorption takes its share first
        if (hasAbsorption && event.getEntity() instanceof LivingEntity victim) {
            try {
                event.setDamage(DamageModifier.ABSORPTION, -Math.min(victim.getAbsorptionAmount(), DAMAGE_CAP));
            } catch (UnsupportedOperationException ignored) {
                // keep vanilla absorption
            }
        }
    }
}
