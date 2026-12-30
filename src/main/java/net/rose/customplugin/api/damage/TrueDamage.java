package net.rose.customplugin.api.damage;

import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.feature.team.TeamManager;
import org.bukkit.GameMode;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Ability damage that ignores armor, enchantments, resistance, shields and the hard hat (absorption still soaks
 * it by default). It uses the normal damage event, so totems, cancellation and kill credit work.
 *
 * <p>Call {@code TrueDamage.register(this)} in onEnable.
 * <pre>
 *   TrueDamage.apply(target, 4.0, attacker);
 *   TrueDamage.of(4.0).attacker(p).type(DamageType.LIGHTNING_BOLT).apply(target);
 * </pre>
 */
public final class TrueDamage implements Listener {

    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private record Pending(double amount, boolean bypassAbsorption) {
    }

    private TrueDamage() {
    }

    /** Registers the listener; safe to call twice. */
    public static void register(Plugin plugin) {
        for (RegisteredListener registered : HandlerList.getRegisteredListeners(plugin)) {
            if (registered.getListener() instanceof TrueDamage) return;
        }
        plugin.getServer().getPluginManager().registerEvents(new TrueDamage(), plugin);
    }

    public static boolean apply(LivingEntity target, double amount, Entity attacker) {
        return of(amount).attacker(attacker).apply(target);
    }

    public static Builder of(double amount) {
        return new Builder(amount);
    }

    /** Whether a true-damage hit is processing. */
    public static boolean isTrueDamage(Entity entity) {
        return PENDING.containsKey(entity.getUniqueId());
    }

    public static final class Builder {
        private final double amount;
        private Entity attacker = null;
        private DamageType type = DamageType.GENERIC;
        private boolean ignoreIFrames = true;
        private boolean bypassAbsorption = false;
        private Vector shieldDirection = null;

        private Builder(double amount) {
            this.amount = amount;
        }

        /** For knockback and kill credit. */
        public Builder attacker(Entity attacker) {
            this.attacker = attacker;
            return this;
        }

        public Builder type(DamageType type) {
            this.type = type;
            return this;
        }

        /** Hit through i-frames (default true). */
        public Builder ignoreIFrames(boolean ignore) {
            this.ignoreIFrames = ignore;
            return this;
        }

        /** Skip absorption (default false). */
        public Builder bypassAbsorption(boolean bypass) {
            this.bypassAbsorption = bypass;
            return this;
        }

        /** Lets a shield stop it; {@link #apply} then returns false. */
        public Builder blockableByShield(Vector travelDirection) {
            this.shieldDirection = travelDirection;
            return this;
        }

        /** Applies damage; false if skipped. */
        public boolean apply(LivingEntity target) {
            if (target == null || target.isDead() || !target.isValid()) return false;
            if (amount <= 0) return false;

            if (target instanceof Player player) {
                GameMode mode = player.getGameMode();
                if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) return false;
            }
            if (target.isInvulnerable()) return false;
            if (attacker != null && AbilityZone.blocks(attacker, target)) return false; // no damage in or into spawn
            if (attacker != null && TeamManager.protects(attacker, target)) return false; // allies and no-PvP teammates

            UUID id = target.getUniqueId();
            if (PENDING.containsKey(id)) return false; // no re-entrancy

            if (shieldDirection != null
                    && target instanceof Player victim
                    && ShieldBlocking.tryBlock(victim, shieldDirection, amount)) {
                return false;
            }

            if (ignoreIFrames) {
                target.setNoDamageTicks(0);
            }

            DamageSource.Builder source = DamageSource.builder(type);
            if (attacker != null) {
                source.withCausingEntity(attacker).withDirectEntity(attacker);
            }

            PENDING.put(id, new Pending(amount, bypassAbsorption));
            try {
                target.damage(amount, source.build());
            } finally {
                PENDING.remove(id);
            }
            return true;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Pending pending = PENDING.get(event.getEntity().getUniqueId());
        if (pending == null) return;

        makeTrue(event, pending.amount(), pending.bypassAbsorption());
    }

    /** Sets base damage and zeroes reductions. */
    @SuppressWarnings("deprecation")
    private static void makeTrue(EntityDamageEvent event, double amount, boolean bypassAbsorption) {
        for (DamageModifier modifier : DamageModifier.values()) {
            if (modifier == DamageModifier.BASE) continue;
            if (!event.isApplicable(modifier)) continue;
            event.setDamage(modifier, 0);
        }
        event.setDamage(DamageModifier.BASE, amount);

        // recompute absorption, which was based on the
        // pre-zeroed number and let damage leak through
        if (!bypassAbsorption
                && event.isApplicable(DamageModifier.ABSORPTION)
                && event.getEntity() instanceof LivingEntity living) {
            double absorbed = Math.min(living.getAbsorptionAmount(), amount);
            event.setDamage(DamageModifier.ABSORPTION, -absorbed);
        }
    }
}
