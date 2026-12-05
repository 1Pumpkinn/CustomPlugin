package net.rose.customPlugin.weapon.unoreverseshield;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.OffhandRouter;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.DeathMessages;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.weapon.metalicmace.MaceDamageCap;
import net.rose.customPlugin.spawn.AbilityZone;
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
 * Uno Reverse Shield.
 * <ul>
 *   <li>F: the enemy you are looking at has their health set to yours. Tapping F twice moves the shield between the
 *       main hand and the offhand instead.</li>
 *   <li>Passive: while blocking with it, whoever hits the shield takes half the damage the hit would have dealt.</li>
 * </ul>
 */
public final class UnoReverseShieldListener extends AbilityListener<UnoReverseShield> {

    private static final String REVERSE_ID = "uno_reverse";
    static final long COOLDOWN_MS = 75_000;
    private static final double RANGE = 30.0;
    /** Longest wait between two F taps. Short, so the ability fires quickly after a single tap. */
    private static final int TAP_WINDOW_TICKS = 6;
    private static final int TAPS_TO_SWAP = 2;
    private static final double RAY_SIZE = 0.6;
    private static final double AIM_CONE_DEGREES = 6.0;
    /** Share of the damage a blocked hit would have done to the attacker (after their own armor) that they take. */
    private static final double REFLECT_SHARE = 0.5;
    /**
     * Whether a mace hit reflected by the shield is limited to the mace damage cap (6 hearts). Off: a slam is
     * reflected with its full smash damage, so the fall bonus counts instead of being cut down to a plain hit.
     */
    private static final boolean MACE_REFLECT_CAPPED = false;
    /** The health swap does nothing at or below this much health (5 hearts), so it can't be used to one-shot. */
    private static final double MIN_HEALTH_TO_SWAP = 10.0;
    /**
     * Whether the health swap also works on a target that has LESS health than you (it then heals them up to yours).
     * The ability is "set their health to yours", so that is the default; set false to make it only ever lower health.
     */
    private static final boolean HEAL_LOWER_TARGETS = true;

    private final DeathMessages deaths;
    private final OffhandRouter router;
    /** Attackers whose reflected damage is being dealt right now (stops two Uno shields reflecting forever). */
    private final Set<UUID> reflecting = new HashSet<>();
    private final Map<UUID, Taps> taps = new HashMap<>();

    /** F presses on the shield: how many so far, and the wait that decides what they mean. */
    private static final class Taps {
        private int count;
        private BukkitTask wait;
    }

    public UnoReverseShieldListener(WeaponContext context, UnoReverseShield weapon) {
        super(context, weapon);
        this.deaths = context.deaths();
        this.router = context.offhand();
    }

    // ------------------------------------------------------------ Ability 1

    /**
     * F with the shield in the MAIN hand, or F with another weapon in the main hand that could not use it (then the
     * shield is in the offhand and just fires the ability). In the main hand it goes through the same tap counting
     * as the offhand: one tap uses the ability, two move the shield to the other hand.
     */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!weapon.isWeapon(player.getInventory().getItemInMainHand())) {
            reverse(player);
            return;
        }
        // Ability on cooldown and another weapon in the offhand: that weapon gets the key.
        if (!ready(player, REVERSE_ID) && router.isCustomWeapon(player.getInventory().getItemInOffHand())) return;
        tap(player, EquipmentSlot.HAND);
    }

    /**
     * Counts F presses. A single tap uses the ability once the short wait for a second tap is over; two quick taps
     * swap the shield between the main hand and the offhand instead (no message).
     */
    private void tap(Player player, EquipmentSlot hand) {
        consumedOffhand(player); // the press is spent here, so a weapon in the other hand stays out of it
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

    /** The ability itself: set the health of the enemy being looked at to the player's own. */
    private void reverse(Player player) {
        if (!ready(player, REVERSE_ID)) return;

        LivingEntity target = Aim.lookedAtOrNear(player, RANGE, RAY_SIZE, AIM_CONE_DEGREES);
        if (target == null) return; // nobody in sight: nothing spent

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
        startCooldown(player, REVERSE_ID, "Uno Reverse", BossBar.Color.RED, COOLDOWN_MS);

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

    /**
     * F with the shield in the OFFHAND and nothing custom in the main hand (a custom weapon there takes the key
     * first, see {@link AbilityListener}). Without this the key would just swap the shield into the main hand.
     */
    @EventHandler(ignoreCancelled = true)
    public void onOffhandPress(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        PlayerInventory inventory = player.getInventory();
        if (!weapon.isWeapon(inventory.getItemInOffHand())) return;
        if (weapon.isWeapon(inventory.getItemInMainHand())) return;
        if (router.isCustomWeapon(inventory.getItemInMainHand())) return;

        event.setCancelled(true);
        if (AbilityZone.contains(player)) return; // abilities are off in the spawn zone
        if (limitDisabled(player, EquipmentSlot.OFF_HAND)) return;
        tap(player, EquipmentSlot.OFF_HAND);
    }

    // -------------------------------------------------------------- Passive

    /**
     * A hit the shield actually blocked (vanilla's blocking modifier is only set when the shield was up, facing the
     * attacker and not disabled) is partly sent back: the attacker takes half of the damage the hit would have
     * done to THEM, so their own armor, protection enchantments and Resistance are already counted in (see
     * {@link ArmorMitigation}). It is applied as true damage so none of that is applied a second time.
     */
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
        if (!Targets.isValidTarget(defender, attacker) || reflecting.contains(attacker.getUniqueId())) return;

        double hit = event.getDamage(DamageModifier.BASE);
        // A slam keeps its full smash damage (fall bonus included): the hit's base damage already carries it.
        // Only cap it when MACE_REFLECT_CAPPED is on, like a mace hit on anyone else is capped by MaceDamageCap.
        if (MACE_REFLECT_CAPPED && event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getDamager() instanceof Player maceUser
                && maceUser.getInventory().getItemInMainHand().getType() == Material.MACE) {
            hit = Math.min(hit, MaceDamageCap.DAMAGE_CAP);
        }
        // What the same hit would do to the attacker wearing what they are wearing: naked they take all of it,
        // in full netherite and protection they take far less.
        double reflected = ArmorMitigation.reduce(attacker, hit, event.getCause()) * REFLECT_SHARE;
        if (reflected <= 0) return;

        reflecting.add(attacker.getUniqueId());
        try {
            deaths.mark(attacker, defender, weapon.key().getKey());
            TrueDamage.of(reflected).attacker(defender).apply(attacker);
        } finally {
            reflecting.remove(attacker.getUniqueId());
        }

        var chest = attacker.getLocation().add(0, attacker.getHeight() * 0.6, 0);
        attacker.getWorld().spawnParticle(Particle.CRIT, chest, 10, 0.3, 0.3, 0.3, 0.25);
        attacker.getWorld().playSound(chest, Sound.ITEM_TRIDENT_RETURN, 0.8f, 1.6f);
    }

    /** The living thing behind a hit: the damager itself, or the shooter of an arrow, trident and the like. */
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
