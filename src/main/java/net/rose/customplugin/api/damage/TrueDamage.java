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
 * True damage helper for ability damage (players and mobs).
 *
 * <p>Ignores armor, enchantments (protection etc), the resistance effect, shield blocking and the hard hat.
 * Absorption hearts still soak it first (use {@link Builder#bypassAbsorption(boolean)} to skip them).
 * It still goes through the normal vanilla damage pipeline ({@link EntityDamageEvent}), so the hurt
 * animation and sound play, totems still trigger, other plugins can still cancel it, and kill credit and
 * death messages work when an attacker is supplied.
 *
 * <p>Setup (once, in onEnable, before any effect that uses it): {@code TrueDamage.register(this);}
 *
 * <p>Usage:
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

    /**
     * Registers the listener that makes the damage true (auto-unregistered when the plugin disables). Safe to call more
     * than once: a second call for a plugin that already has it does nothing, so a feature can register it defensively.
     */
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

    /** True while a true-damage hit is being processed on this entity. */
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

        /** Source of the damage (knockback direction + kill credit). */
        public Builder attacker(Entity attacker) {
            this.attacker = attacker;
            return this;
        }

        public Builder type(DamageType type) {
            this.type = type;
            return this;
        }

        /** If true (default) the hit lands even during invulnerability frames. */
        public Builder ignoreIFrames(boolean ignore) {
            this.ignoreIFrames = ignore;
            return this;
        }

        /** If true absorption hearts are skipped and the damage hits real health. Default false: absorption hearts soak it. */
        public Builder bypassAbsorption(boolean bypass) {
            this.bypassAbsorption = bypass;
            return this;
        }

        /**
         * Marks this as a projectile-style hit that a raised shield can stop. {@code travelDirection} is the way
         * the attack is moving (attacker to victim). If the victim blocks it nothing is dealt and
         * {@link #apply} returns false, so callers should skip their on-hit effects then.
         */
        public Builder blockableByShield(Vector travelDirection) {
            this.shieldDirection = travelDirection;
            return this;
        }

        /** Applies the damage. Returns false if skipped (invalid, dead, creative, invulnerable...). */
        public boolean apply(LivingEntity target) {
            if (target == null || target.isDead() || !target.isValid()) return false;
            if (amount <= 0) return false;

            if (target instanceof Player player) {
                GameMode mode = player.getGameMode();
                if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) return false;
            }
            if (target.isInvulnerable()) return false;
            if (attacker != null && AbilityZone.blocks(attacker, target)) return false; // no ability damage in or into spawn
            if (attacker != null && TeamManager.protects(attacker, target)) return false; // allies, and teammates with team PvP off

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

    /** Sets the event's base damage to {@code amount} and zeroes everything that would reduce it (armor, enchants, resistance). */
    @SuppressWarnings("deprecation")
    private static void makeTrue(EntityDamageEvent event, double amount, boolean bypassAbsorption) {
        for (DamageModifier modifier : DamageModifier.values()) {
            if (modifier == DamageModifier.BASE) continue;
            if (!event.isApplicable(modifier)) continue;
            event.setDamage(modifier, 0);
        }
        event.setDamage(DamageModifier.BASE, amount);

        // The vanilla absorption modifier was worked out before the other modifiers were zeroed (so from a smaller
        // number), which let part of the hit leak through to real health: recompute it from the full amount.
        if (!bypassAbsorption
                && event.isApplicable(DamageModifier.ABSORPTION)
                && event.getEntity() instanceof LivingEntity living) {
            double absorbed = Math.min(living.getAbsorptionAmount(), amount);
            event.setDamage(DamageModifier.ABSORPTION, -absorbed);
        }
    }
}
