package net.rose.customplugin.listener;

import net.rose.customplugin.api.damage.TrueDamage;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.inventory.EntityEquipment;

/**
 * No spear hit, vanilla or custom, takes more than 5 hearts (health and absorption together), whether it is a jab or a
 * charge. Spear abilities deal their own true damage, which is already below this.
 */
public final class SpearDamageCap implements Listener {

    private static final double MAX_DAMAGE = 10.0; // 5 hearts
    private static final int SEARCH_STEPS = 24;

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!isSpearHit(event) || TrueDamage.isTrueDamage(event.getEntity()) || taken(event) <= MAX_DAMAGE) return;

        // Armor and the rest don't scale evenly, so search for the raw damage that ends up at the cap.
        double low = 0;
        double high = event.getDamage();
        for (int i = 0; i < SEARCH_STEPS; i++) {
            double middle = (low + high) / 2;
            event.setDamage(middle);
            if (taken(event) > MAX_DAMAGE) high = middle;
            else low = middle;
        }
        event.setDamage(low);
    }

    /** A charge (the spear damage type, from either hand) or a jab with a spear in the main hand. */
    private static boolean isSpearHit(EntityDamageByEntityEvent event) {
        if (event.getDamageSource().getDamageType().getKey().getKey().equals("spear")) return true;
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return false;
        if (!(event.getDamager() instanceof LivingEntity attacker)) return false;
        EntityEquipment equipment = attacker.getEquipment();
        return equipment != null && equipment.getItemInMainHand().getType().name().endsWith("_SPEAR");
    }

    /** Damage after all reductions, counting what absorption hearts soak up. */
    @SuppressWarnings("deprecation")
    private static double taken(EntityDamageByEntityEvent event) {
        double absorbed = event.isApplicable(DamageModifier.ABSORPTION)
                ? -event.getDamage(DamageModifier.ABSORPTION) : 0;
        return event.getFinalDamage() + absorbed;
    }
}
