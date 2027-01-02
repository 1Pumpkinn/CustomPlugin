package net.rose.customplugin.api.damage;

import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Marks ability hits that go through normal defences (unlike {@link TrueDamage}) but aren't a swing of the held weapon,
 * so on-hit enchants can leave them alone.
 */
public final class AbilityDamage {

    private static final Set<UUID> ACTIVE = new HashSet<>();

    private AbilityDamage() {
    }

    public static void apply(LivingEntity target, double amount, DamageSource source) {
        run(target, () -> target.damage(amount, source));
    }

    public static void run(LivingEntity target, Runnable damage) {
        boolean added = ACTIVE.add(target.getUniqueId());
        try {
            damage.run();
        } finally {
            if (added) ACTIVE.remove(target.getUniqueId());
        }
    }

    /** Whether the hit being processed on this entity is ability damage, true damage included. */
    public static boolean isAbilityDamage(Entity entity) {
        return ACTIVE.contains(entity.getUniqueId()) || TrueDamage.isTrueDamage(entity);
    }
}
