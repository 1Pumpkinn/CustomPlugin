package net.rose.customplugin.weapon.bloodthirstscythe;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bloodthirst Scythe: every melee hit stores a little health, offhand starts Vampire Frenzy (hits lifesteal until it runs out or
 * the wielder is hit), and crouch + offhand spends everything stored to heal the wielder, with a cooldown of 1s per 0.1 hearts actually healed. Stored health is kept in HP (2 HP = 1 heart).
 */
public final class BloodthirstScytheListener extends AbilityListener<BloodthirstScythe> {

    private static final double HP_PER_HIT = 0.6;           // 0.3 hearts
    private static final double MAX_STORED_HP = 8.0;        // 4 hearts

    private static final long FRENZY_COOLDOWN_MS = 30_000;
    private static final long FRENZY_TICKS = 10 * 20;
    /** Share of the damage dealt that is healed during the frenzy. */
    private static final double FRENZY_LIFESTEAL = 0.3;

    /** The cooldown scales with what was healed: every 0.1 hearts healed is 1 second (4 hearts healed = 40s). */
    private static final long HEAL_COOLDOWN_MS_PER_TENTH_HEART = 1_000;

    private static final String FRENZY_ID = "bloodthirst_frenzy";
    private static final String HEAL_ID = "bloodthirst_heal";
    private static final String STORE_ID = "bloodthirst_store";

    private static final BlockData BLOOD_BLOCK = Material.REDSTONE_BLOCK.createBlockData();
    private static final Particle.DustOptions BLOOD_DUST = new Particle.DustOptions(Color.fromRGB(0xC4, 0x12, 0x1F), 1.2f);

    /** Players in a frenzy -> the task that ends it. */
    private final Map<UUID, BukkitTask> frenzied = new HashMap<>();
    private final Map<UUID, Double> stored = new HashMap<>();
    private final Set<UUID> barShown = new HashSet<>();

    public BloodthirstScytheListener(WeaponContext context, BloodthirstScythe scythe) {
        super(context, scythe);
    }

    /** Melee hits with the scythe store health, unless the heal is on cooldown. Only real melee counts, so sweeps and ability damage don't. */
    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        // Lifesteal comes first: it works even while the heal is on cooldown.
        if (frenzied.containsKey(attacker.getUniqueId()) && !attacker.isDead() && event.getFinalDamage() > 0) {
            attacker.heal(event.getFinalDamage() * FRENZY_LIFESTEAL, EntityRegainHealthEvent.RegainReason.CUSTOM);
            attacker.getWorld().spawnParticle(Particle.HEART, attacker.getLocation().add(0, 2.0, 0),
                    2, 0.3, 0.2, 0.3, 0.0);
        }

        if (cooldowns.isOnCooldown(attacker, HEAL_ID)) return; // no new blood while the heal is on cooldown

        victim.getWorld().spawnParticle(Particle.BLOCK, victim.getLocation().add(0, 1.0, 0),
                12, 0.25, 0.4, 0.25, 0.0, BLOOD_BLOCK);

        double before = stored.getOrDefault(attacker.getUniqueId(), 0.0);
        double after = Math.min(MAX_STORED_HP, before + HP_PER_HIT);
        if (after == before) return; // already full
        stored.put(attacker.getUniqueId(), after);
        refreshBar(attacker);
    }

    /** Offhand key (F) while holding the scythe: Vampire Frenzy, or heal when crouching. The swap itself is always cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (sneaking) {
            consumeHearts(player);
        } else {
            startFrenzy(player);
        }
    }

    private void startFrenzy(Player player) {
        if (cooldowns.isOnCooldown(player, FRENZY_ID)) return; // boss bar already shows the time left

        cooldowns.start(player, FRENZY_ID, "Vampire Frenzy", FRENZY_COOLDOWN_MS);
        endFrenzy(player, null);
        frenzied.put(player.getUniqueId(), plugin.getServer().getScheduler().runTaskLater(plugin,
                () -> endFrenzy(player, "Vampire Frenzy faded"), FRENZY_TICKS));

        player.getWorld().spawnParticle(Particle.DUST, player.getLocation().add(0, 1.0, 0),
                40, 0.4, 0.6, 0.4, 0.0, BLOOD_DUST);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.6f, 1.6f);
    }

    /** Ends the frenzy if one is running. A null message ends it silently. */
    private void endFrenzy(Player player, String message) {
        BukkitTask task = frenzied.remove(player.getUniqueId());
        if (task == null) return;
        task.cancel();
        if (message != null) player.sendActionBar(Component.text(message, NamedTextColor.GRAY));
    }

    /**
     * Being hit by someone or something else breaks the frenzy. Poison, fire, falls, thorns and hits fully stopped by
     * a shield don't count.
     */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrenziedHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!frenzied.containsKey(player.getUniqueId())) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.THORNS) return;
        if (player.equals(event.getDamageSource().getCausingEntity())) return; // own ender pearl, TNT...
        if (event.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING)
                && event.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) < 0
                && event.getFinalDamage() <= 0) return;

        endFrenzy(player, "Vampire Frenzy broken!");
    }

    private void consumeHearts(Player player) {
        if (cooldowns.isOnCooldown(player, HEAL_ID)) return;
        double hp = stored.getOrDefault(player.getUniqueId(), 0.0);
        if (hp <= 0) return;

        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        double max = maxHealth == null ? 20.0 : maxHealth.getValue();
        if (player.getHealth() >= max) return; // already full: keep the hearts instead of wasting them

        stored.remove(player.getUniqueId());
        refreshBar(player);

        double healed = Math.min(hp, max - player.getHealth()); // what actually goes in, not what was stored
        player.heal(hp, EntityRegainHealthEvent.RegainReason.CUSTOM);
        long tenths = Math.round(healed / 2.0 * 10.0); // HP -> hearts -> tenths of a heart
        if (tenths > 0) {
            cooldowns.start(player, HEAL_ID, "Blood Spend", tenths * HEAL_COOLDOWN_MS_PER_TENTH_HEART);
        }

        Location at = player.getLocation().add(0, 1.0, 0);
        player.getWorld().spawnParticle(Particle.HEART, at, 8, 0.4, 0.5, 0.4, 0.0);
        player.getWorld().spawnParticle(Particle.DUST, at, 25, 0.4, 0.6, 0.4, 0.0, BLOOD_DUST);
        player.getWorld().playSound(at, Sound.ENTITY_GENERIC_DRINK, 1f, 0.7f);
        player.getWorld().playSound(at, Sound.BLOCK_SOUL_SAND_BREAK, 0.8f, 1.4f);
    }

    /** Shows the stored hearts as a primed boss bar, or hides it when nothing is stored. */
    private void refreshBar(Player player) {
        UUID id = player.getUniqueId();
        double hp = stored.getOrDefault(id, 0.0);
        if (hp <= 0) {
            hideBar(player);
            return;
        }
        if (barShown.add(id)) {
            cooldowns.prime(player, STORE_ID, "Bloodthirst");
        }
        cooldowns.updatePrimed(player, STORE_ID,
                Component.text(String.format("Bloodthirst - %.1f/%.0f hearts", hp / 2.0, MAX_STORED_HP / 2.0),
                        NamedTextColor.WHITE),
                (float) (hp / MAX_STORED_HP));
    }

    private void hideBar(Player player) {
        if (barShown.remove(player.getUniqueId())) {
            cooldowns.unprime(player, STORE_ID);
        }
    }

    /** The bar only shows while the scythe is in hand. */
    @EventHandler
    public void onHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (weapon.isWeapon(player.getInventory().getItem(event.getNewSlot()))) {
            refreshBar(player);
        } else {
            hideBar(player);
        }
    }

    @Override
    protected void onWeaponDropped(Player player) {
        endFrenzy(player, null);
        stored.remove(player.getUniqueId());
        hideBar(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        endFrenzy(player, null);
        stored.remove(player.getUniqueId());
        hideBar(player);
    }

    @Override
    protected void onPlayerJoin(Player player) {
        if (weapon.isWeapon(player.getInventory().getItemInMainHand())) {
            refreshBar(player);
        }
    }

    @Override
    protected void onPlayerQuit(Player player) {
        endFrenzy(player, null);
        barShown.remove(player.getUniqueId()); // hideAll drops primed bars; stored hearts are kept
    }
}
