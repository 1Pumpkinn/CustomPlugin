package net.rose.customplugin.weapon.rapier;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Offhand (F) with the Rapier: {@value #REACH_BONUS} block of extra entity reach for 10 seconds. The bonus only applies
 * while the rapier is in the main hand (and outside the spawn zone), so it can't be carried over to another weapon; the
 * 10 seconds keep running while it is put away. Dying, dropping the rapier or leaving ends it. The cooldown starts when
 * the ability does. A ring of particles circles the player's waist while the extra reach is applied.
 *
 * <p>Passive: a sprint hit has a {@value #DOUBLE_HIT_PERCENT}% chance to hit twice.
 */
public final class RapierListener extends AbilityListener<Rapier> {

    private static final String REACH_ID = "rapier_reach";
    private static final long REACH_COOLDOWN_MS = 20_000;
    private static final int REACH_DURATION_TICKS = 10 * 20;
    private static final double REACH_BONUS = 1.0;

    private static final int RING_INTERVAL_TICKS = 3;
    private static final int RING_POINTS = 16;
    private static final double RING_RADIUS = 0.9;
    private static final Particle.DustOptions RING_DUST =
            new Particle.DustOptions(Color.fromRGB(Rapier.COLOR.value()), 0.9f);

    private static final int DOUBLE_HIT_PERCENT = 5;
    private static final long DOUBLE_HIT_DELAY_TICKS = 4;

    /** The running reach boost of each player. Cleared when it ends, and on quit, death and drop. */
    private final Map<UUID, BukkitRunnable> boosts = new HashMap<>();
    private final NamespacedKey reachKey = key(REACH_ID);

    public RapierListener(WeaponContext context, Rapier rapier) {
        super(context, rapier);
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!wields(player)) return; // pressed from the offhand: the reach would do nothing there
        if (onCooldown(player, REACH_ID)) return; // the boss bar already shows the time left

        startCooldown(player, REACH_ID, "Long Reach", REACH_COOLDOWN_MS);
        end(player);
        setReach(player, true);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1f, 1.6f);

        BukkitRunnable boost = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || ++ticks >= REACH_DURATION_TICKS) {
                    end(player);
                    player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.6f, 1.8f);
                    return;
                }
                boolean active = wields(player) && !AbilityZone.contains(player);
                setReach(player, active);
                if (active && ticks % RING_INTERVAL_TICKS == 0 && !player.isInvisible()) drawRing(player, ticks);
            }
        };
        boosts.put(player.getUniqueId(), boost);
        boost.runTaskTimer(plugin, 1L, 1L);
    }

    /** A slowly turning ring around the waist, so others can tell the extra reach is the ability. */
    private void drawRing(Player player, int ticks) {
        Location centre = player.getLocation().add(0, player.getHeight() * 0.5, 0);
        double offset = ticks * 0.08;
        for (int i = 0; i < RING_POINTS; i++) {
            double angle = offset + Math.PI * 2 * i / RING_POINTS;
            Location point = centre.clone().add(Math.cos(angle) * RING_RADIUS, 0, Math.sin(angle) * RING_RADIUS);
            player.getWorld().spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, RING_DUST);
        }
    }

    /** Takes the reach away the moment the player switches slot, before they can attack with the next item. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeldChange(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (!boosts.containsKey(player.getUniqueId())) return;
        setReach(player, weapon.isWeapon(player.getInventory().getItem(event.getNewSlot()))
                && !AbilityZone.contains(player));
    }

    private void setReach(Player player, boolean active) {
        AttributeInstance reach = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        if (reach == null) return;
        if (!active) {
            reach.removeModifier(reachKey);
        } else if (reach.getModifier(reachKey) == null) {
            reach.addTransientModifier(new AttributeModifier(
                    reachKey, REACH_BONUS, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
        }
    }

    private void end(Player player) {
        BukkitRunnable boost = boosts.remove(player.getUniqueId());
        if (boost != null) boost.cancel();
        setReach(player, false);
    }

    /** Ends every boost; call from onDisable. */
    public void endAll() {
        for (UUID id : new ArrayList<>(boosts.keySet())) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null) end(player);
        }
        boosts.clear();
    }

    /**
     * Sprint hits: a {@value #DOUBLE_HIT_PERCENT}% chance to hit twice, the second hit dealing as much as the first
     * (true damage, so it lands through the invulnerability frames). Other true damage doesn't count.
     */
    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        if (!attacker.isSprinting()) return;
        if (ThreadLocalRandom.current().nextInt(100) >= DOUBLE_HIT_PERCENT) return;

        markDeath(victim, attacker);
        doubleHit(attacker, victim, event.getFinalDamage());
    }

    /**
     * The second hit of a double hit: lands {@value #DOUBLE_HIT_DELAY_TICKS} ticks after the first so it is seen and
     * heard as its own hit, with a burst of sparks, a sweep, a sound and an action bar "Double Hit!" for the attacker.
     */
    private void doubleHit(Player attacker, LivingEntity victim, double damage) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!victim.isValid() || victim.isDead() || !attacker.isOnline()) return;
            markDeath(victim, attacker);
            if (!TrueDamage.of(damage).attacker(attacker).type(DamageType.PLAYER_ATTACK).apply(victim)) return;

            World world = victim.getWorld();
            Location chest = victim.getLocation().add(0, victim.getHeight() / 2, 0);
            world.spawnParticle(Particle.CRIT, chest, 25, 0.3, 0.4, 0.3, 0.4);
            world.spawnParticle(Particle.ENCHANTED_HIT, chest, 20, 0.3, 0.4, 0.3, 0.3);
            world.spawnParticle(Particle.SWEEP_ATTACK, chest, 1, 0, 0, 0, 0);
            world.playSound(chest, Sound.ENTITY_PLAYER_ATTACK_STRONG, 1.0f, 1.6f);
            world.playSound(chest, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.9f);
        }, DOUBLE_HIT_DELAY_TICKS);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        end(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        end(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        end(player);
    }
}
