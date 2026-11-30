package net.rose.customPlugin.listener.armor;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.item.armor.VerdantArmor;
import net.rose.customPlugin.item.armor.VerdantArmor.Piece;
import net.rose.customPlugin.util.AbilityZone;
import net.rose.customPlugin.util.CooldownBars;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

/**
 * The Verdant armor's abilities.
 * <ul>
 *   <li>Helmet: no suffocation damage.</li>
 *   <li>Chestplate: Resistance I and Slowness I. With the full set on, Resistance I and no Slowness.</li>
 *   <li>Leggings: a hit that leaves you below {@link VerdantArmor#LOW_HEALTH_HEARTS} hearts gives Turtle Master IV
 *       for a few seconds, then a long cooldown.</li>
 *   <li>Boots: melee hits do extra damage while crawling or swimming.</li>
 * </ul>
 * The chestplate effects are short and refreshed every few ticks, so they end by themselves when the armor comes off.
 */
public final class VerdantArmorListener implements Listener {

    private static final String TURTLE_ID = "verdant_turtle";
    private static final int REFRESH_TICKS = 10;
    private static final int EFFECT_TICKS = 30;
    private static final int TURTLE_AMPLIFIER = 3;

    private final JavaPlugin plugin;
    private final VerdantArmor armor;
    private final CooldownBars cooldowns;
    private final BukkitTask refresh;

    public VerdantArmorListener(JavaPlugin plugin, VerdantArmor armor, CooldownBars cooldowns) {
        this.plugin = plugin;
        this.armor = armor;
        this.cooldowns = cooldowns;
        this.refresh = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refreshEffects, REFRESH_TICKS, REFRESH_TICKS);
    }

    public void shutdown() {
        refresh.cancel();
    }

    private void refreshEffects() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.isDead() || !armor.isWearing(player, Piece.CHESTPLATE) || AbilityZone.contains(player)) {
                clearOwnSlowness(player);
                continue;
            }
            grant(player, PotionEffectType.RESISTANCE);
            if (armor.isWearingSet(player)) {
                clearOwnSlowness(player);
            } else {
                grant(player, PotionEffectType.SLOWNESS);
            }
        }
    }

    /** Gives the level I effect, unless the player already has something stronger or longer from another source. */
    private void grant(Player player, PotionEffectType type) {
        PotionEffect current = player.getPotionEffect(type);
        if (current != null && (current.getAmplifier() > 0 || current.getDuration() > EFFECT_TICKS)) return;
        player.addPotionEffect(new PotionEffect(type, EFFECT_TICKS, 0, true, false, true));
    }

    /** Removes the chestplate's own Slowness I (short, level I, ambient) the moment the set is complete or the armor is off. */
    private void clearOwnSlowness(Player player) {
        PotionEffect current = player.getPotionEffect(PotionEffectType.SLOWNESS);
        if (current != null && current.isAmbient() && current.getAmplifier() == 0 && current.getDuration() <= EFFECT_TICKS) {
            player.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSuffocate(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.SUFFOCATION) return;
        if (event.getEntity() instanceof Player player
                && armor.isWearing(player, Piece.HELMET)
                && !AbilityZone.contains(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        double remaining = player.getHealth() - event.getFinalDamage();
        if (remaining <= 0.0 || remaining >= VerdantArmor.LOW_HEALTH_HEARTS * 2.0) return;
        if (!armor.isWearing(player, Piece.LEGGINGS)
                || AbilityZone.contains(player)
                || cooldowns.isOnCooldown(player, TURTLE_ID)) {
            return;
        }
        cooldowns.start(player, TURTLE_ID, "Verdant Shell", BossBar.Color.GREEN,
                VerdantArmor.TURTLE_COOLDOWN_SECONDS * 1000L);
        // The hit is still being applied: the effects go on once it is done.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.isDead()) return;
            int ticks = VerdantArmor.TURTLE_SECONDS * 20;
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, TURTLE_AMPLIFIER));
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, TURTLE_AMPLIFIER));
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_TURTLE, 1.0f, 0.8f);
        });
    }

    /** The crawling and swimming poses are the same pose in the game, so this covers both. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player player)
                || player.getPose() != Pose.SWIMMING
                || !armor.isWearing(player, Piece.BOOTS)
                || AbilityZone.contains(player)) {
            return;
        }
        event.setDamage(event.getDamage() + VerdantArmor.BOOTS_BONUS_DAMAGE);
    }
}
