package net.rose.customPlugin.weapon.metalicmace;

import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;

/**
 * Caps what a single mace hit (smash bonus included) can deal to any target, players and mobs, at 5 hearts.
 * Method from peroxide-dev/macedamagecap: when the hit is over the cap, the reduction modifiers (armor, blocking,
 * magic, resistance...) are zeroed and the base damage is set to the cap, so the target loses exactly the cap.
 *
 * <p>Absorption hearts still soak the capped hit first, like any other damage: the absorption modifier is worked out
 * again from the capped amount. (It used to be zeroed, which sent the whole hit straight through the golden hearts
 * to real health.)
 */
@SuppressWarnings("deprecation")
public final class MaceDamageCap implements Listener {

    /** Most a single mace hit can deal, in health points (5 hearts). Optionally applied to the Uno Reverse Shield reflect (see MACE_REFLECT_CAPPED there). */
    public static final double DAMAGE_CAP = 10.0;

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMaceHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (attacker.getInventory().getItemInMainHand().getType() != Material.MACE) return;

        // A hit a shield has blocked stays blocked: zeroing the blocking modifier below would send it through the
        // shield (and stop the Uno Reverse Shield from seeing it).
        if (event.isApplicable(DamageModifier.BLOCKING) && event.getDamage(DamageModifier.BLOCKING) < 0) return;

        boolean hasAbsorption = event.isApplicable(DamageModifier.ABSORPTION);

        // What the hit would deal before absorption hearts soak any of it (the absorption modifier is negative).
        double beforeAbsorption = event.getFinalDamage();
        if (hasAbsorption) beforeAbsorption -= event.getDamage(DamageModifier.ABSORPTION);
        // A heavily armored target can already be taking less than the cap: never raise that.
        if (beforeAbsorption <= DAMAGE_CAP) return;

        for (DamageModifier modifier : DamageModifier.values()) {
            if (modifier == DamageModifier.BASE || modifier == DamageModifier.ABSORPTION) continue;
            if (!event.isApplicable(modifier)) continue;
            try {
                event.setDamage(modifier, 0);
            } catch (UnsupportedOperationException ignored) {
                // this modifier can't be changed on this event
            }
        }
        event.setDamage(DamageModifier.BASE, DAMAGE_CAP);

        // Absorption hearts take their share of the capped hit; only the rest reaches health.
        if (hasAbsorption && event.getEntity() instanceof LivingEntity victim) {
            try {
                event.setDamage(DamageModifier.ABSORPTION, -Math.min(victim.getAbsorptionAmount(), DAMAGE_CAP));
            } catch (UnsupportedOperationException ignored) {
                // leave the vanilla absorption as it is
            }
        }
    }
}
