package net.rose.customplugin.weapon.unoreverseshield;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.OffhandRouter;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Aim;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.weapon.metalicmace.MaceDamageCap;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageModifier;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * <ul>
 *   <li>F: sets the aimed enemy's health to yours. Double-tap F to swap hands.</li>
 *   <li>Passive: blocked hits reflect half the damage.</li>
 * </ul>
 */
public final class UnoReverseShieldListener extends AbilityListener<UnoReverseShield> {

    private static final String REVERSE_ID = "uno_reverse";
    static final long COOLDOWN_MS = 75_000;
    private static final double RANGE = 30.0;
    /** Double-tap window. */
    private static final int TAP_WINDOW_TICKS = 6;
    private static final int TAPS_TO_SWAP = 2;
    private static final double RAY_SIZE = 0.6;
    private static final double AIM_CONE_DEGREES = 6.0;
    /** Reflected fraction, after the attacker's armor. */
    private static final double REFLECT_SHARE = 0.5;
    /** No swap at or below 5 hearts, to prevent one-shots. */
    private static final double MIN_HEALTH_TO_SWAP = 10.0;
    /** Whether the swap can also heal a lower target. */
    private static final boolean HEAL_LOWER_TARGETS = true;

    private final OffhandRouter router;
    /** Prevents two shields reflecting forever. */
    private final Set<UUID> reflecting = new HashSet<>();
    private final Map<UUID, Taps> taps = new HashMap<>();

    /** F tap count and pending task. */
    private static final class Taps {
        private int count;
        private BukkitTask wait;
    }

    public UnoReverseShieldListener(WeaponContext context, UnoReverseShield weapon) {
        super(context, weapon);
        this.router = context.offhand();
    }

    /** F from the main hand, or passed on to the offhand shield. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!weapon.isWeapon(player.getInventory().getItemInMainHand())) {
            reverse(player);
            return;
        }
        // on cooldown: let the offhand weapon use F
        if (onCooldown(player, REVERSE_ID) && router.isCustomWeapon(player.getInventory().getItemInOffHand())) return;
        tap(player, EquipmentSlot.HAND);
    }

    /** Single tap uses the ability; double tap swaps hands. */
    private void tap(Player player, EquipmentSlot hand) {
        markOffhandUsed(player); // stops the other hand's weapon using this press
        Taps state = taps.computeIfAbsent(player.getUniqueId(), id -> new Taps());
        if (state.wait != null) state.wait.cancel();
        state.count++;

        if (state.count >= TAPS_TO_SWAP) {
            clearTaps(player);
            PlayerInventory inventory = player.getInventory();
            ItemStack main = inventory.getItemInMainHand();
            inventory.setItemInMainHand(inventory.getItemInOffHand());
            inventory.setItemInOffHand(main);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1.0f, 1.2f);
            return;
        }

        state.wait = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            taps.remove(player.getUniqueId());
            if (!player.isOnline() || player.isDead()) return;
            ItemStack held = hand == EquipmentSlot.HAND
                    ? player.getInventory().getItemInMainHand()
                    : player.getInventory().getItemInOffHand();
            if (weapon.isWeapon(held)) reverse(player);
        }, TAP_WINDOW_TICKS);
    }

    private void clearTaps(Player player) {
        Taps state = taps.remove(player.getUniqueId());
        if (state != null && state.wait != null) state.wait.cancel();
    }

    /** Sets the aimed enemy's health to yours. */
    private void reverse(Player player) {
        if (onCooldown(player, REVERSE_ID)) return;

        LivingEntity target = Aim.crosshairTargetOrNear(player, RANGE, RAY_SIZE, AIM_CONE_DEGREES);
        if (target == null) return; // no target, nothing spent

        double mine = player.getHealth();
        if (mine < MIN_HEALTH_TO_SWAP) {
            player.sendActionBar(Component.text("Need at least 5 hearts to use Uno Reverse", NamedTextColor.RED));
            return; // nothing spent
        }
        AttributeInstance maxHealth = target.getAttribute(Attribute.MAX_HEALTH);
        double cap = maxHealth == null ? mine : maxHealth.getValue();
        double newHealth = Math.min(mine, cap);
        if (newHealth <= 0 || Targets.isGone(target)) return;
        if (!HEAL_LOWER_TARGETS && newHealth >= target.getHealth()) return;

        target.setHealth(newHealth);
        startCooldown(player, REVERSE_ID, "Uno Reverse", COOLDOWN_MS);

        effects(player, target);
    }

    private void effects(Player player, LivingEntity target) {
        var from = player.getEyeLocation();
        var to = target.getLocation().add(0, target.getHeight() * 0.5, 0);
        var step = to.toVector().subtract(from.toVector());
        double length = step.length();
        if (length > 0.1) {
            step.normalize().multiply(0.5);
            var point = from.clone();
            for (double travelled = 0; travelled < length; travelled += 0.5) {
                point.add(step);
                player.getWorld().spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0,
                        new Particle.DustOptions(org.bukkit.Color.fromRGB(0xD62828), 1.2f));
            }
        }
        target.getWorld().spawnParticle(Particle.ENCHANTED_HIT, to, 25, 0.4, 0.5, 0.4, 0.3);
        target.getWorld().playSound(to, Sound.ENTITY_ENDER_EYE_DEATH, 1.0f, 1.4f);
        player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RETURN, 1.0f, 1.3f);
    }

    /** F with the shield in the offhand; otherwise it would just swap hands. */
    @EventHandler(ignoreCancelled = true)
    public void onOffhandPress(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        if (!weapon.isWeapon(inventory.getItemInOffHand())) return;
        if (weapon.isWeapon(inventory.getItemInMainHand())) return;
        if (router.isCustomWeapon(inventory.getItemInMainHand())) return;

        event.setCancelled(true);
        if (AbilityZone.contains(player)) return; // no abilities in spawn
        if (limitDisabled(player, EquipmentSlot.OFF_HAND)) return;
        tap(player, EquipmentSlot.OFF_HAND);
    }

    /** Reflects half of what a blocked hit would do to the attacker, as true damage. */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockedHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player defender)) return;
        if (!event.isApplicable(DamageModifier.BLOCKING) || event.getDamage(DamageModifier.BLOCKING) >= 0) return;
        if (!defender.isBlocking()) return;

        EquipmentSlot hand = defender.getActiveItemHand();
        ItemStack shield = defender.getInventory().getItem(hand);
        if (!weapon.isWeapon(shield) || limitDisabled(defender, hand)) return;

        LivingEntity attacker = attackerOf(event.getDamager());
        if (attacker == null || attacker.equals(defender)) return;
        if (!Targets.canTarget(defender, attacker) || reflecting.contains(attacker.getUniqueId())) return;

        double hit = event.getDamage(DamageModifier.BASE);
        // based on the attacker's own armor
        double reflected = ArmorMitigation.reduce(attacker, hit, event.getCause());
        // mace hits stay capped,
        // so reflected ones are too
        if (event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getDamager() instanceof Player maceUser
                && maceUser.getInventory().getItemInMainHand().getType() == Material.MACE) {
            reflected = Math.min(reflected, MaceDamageCap.DAMAGE_CAP);
        }
        reflected *= REFLECT_SHARE;
        if (reflected <= 0) return;

        reflecting.add(attacker.getUniqueId());
        try {
            markDeath(attacker, defender);
            TrueDamage.of(reflected).attacker(defender).apply(attacker);
        } finally {
            reflecting.remove(attacker.getUniqueId());
        }

        var chest = attacker.getLocation().add(0, attacker.getHeight() * 0.6, 0);
        attacker.getWorld().spawnParticle(Particle.CRIT, chest, 10, 0.3, 0.3, 0.3, 0.25);
        attacker.getWorld().playSound(chest, Sound.ITEM_TRIDENT_RETURN, 0.8f, 1.6f);
    }

    /** Damager, or the projectile's shooter. */
    private static LivingEntity attackerOf(Entity damager) {
        if (damager instanceof LivingEntity living) return living;
        if (damager instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof LivingEntity living) return living;
        }
        return null;
    }

    @Override
    protected void onPlayerQuit(Player player) {
        reflecting.remove(player.getUniqueId());
        clearTaps(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        reflecting.remove(player.getUniqueId());
        clearTaps(player);
    }

    @Override
    protected void onWeaponDropped(Player player) {
        clearTaps(player);
    }
}
