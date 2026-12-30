package net.rose.customplugin.weapon.santachestplate;

import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.feature.limit.WeaponLimit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Cancels lethal damage on a cooldown, leaving {@link SantaChestplate#SAVED_HEALTH}, and releases a
 * {@link SnowStorm}. Triggers before totems; void and /kill still kill.
 */
public final class SantaChestplateListener implements Listener {

    private static final String SAVE_ID = "santa_save";
    /** Chestplate inventory slot. */
    private static final int CHESTPLATE_SLOT = 38;
    /** Immunity after a save so a combo can't finish them. */
    private static final long GRACE_MS = 1_000;

    private final JavaPlugin plugin;
    private final DeathMessages deaths;
    private final SantaChestplate chestplate;
    private final WeaponLimit limit;
    private final CooldownBars cooldowns;
    private final Map<UUID, Long> graceUntil = new HashMap<>();
    private final Map<UUID, SnowStorm> storms = new HashMap<>();

    public SantaChestplateListener(JavaPlugin plugin, SantaChestplate chestplate, WeaponLimit limit,
                                   CooldownBars cooldowns, DeathMessages deaths) {
        this.plugin = plugin;
        this.deaths = deaths;
        this.chestplate = chestplate;
        this.limit = limit;
        this.cooldowns = cooldowns;
    }

    public void shutdown() {
        graceUntil.clear();
        storms.values().forEach(SnowStorm::cancel);
        storms.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        cooldowns.resume(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        graceUntil.remove(event.getPlayer().getUniqueId());
        cooldowns.hideAll(event.getPlayer());
        stopStorm(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        stopStorm(event.getEntity().getUniqueId());
    }

    private void stopStorm(UUID id) {
        SnowStorm storm = storms.remove(id);
        if (storm != null) storm.cancel();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.VOID || cause == EntityDamageEvent.DamageCause.KILL) return;

        if (System.currentTimeMillis() < graceUntil.getOrDefault(player.getUniqueId(), 0L)) {
            event.setCancelled(true);
            return;
        }
        if (event.getFinalDamage() < player.getHealth()) return;
        if (!chestplate.isWorn(player) || limit.disabledSlots(player).containsKey(CHESTPLATE_SLOT)) return;
        if (AbilityZone.contains(player) || cooldowns.isOnCooldown(player, SAVE_ID)) return;

        event.setCancelled(true);
        save(player);
    }

    private void save(Player player) {
        graceUntil.put(player.getUniqueId(), System.currentTimeMillis() + GRACE_MS);
        AttributeInstance health = player.getAttribute(Attribute.MAX_HEALTH);
        double max = health == null ? SantaChestplate.SAVED_HEALTH : health.getValue();
        player.setHealth(Math.min(max, SantaChestplate.SAVED_HEALTH));
        player.setFireTicks(0);
        player.setFreezeTicks(0);
        cooldowns.start(player, SAVE_ID, "Santa's Last Gift", SantaChestplate.COOLDOWN_SECONDS * 1000L);
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, SoundCategory.PLAYERS, 0.8f, 1.4f);
        player.getWorld().spawnParticle(Particle.SNOWFLAKE, player.getLocation().add(0, 1, 0), 60, 0.5, 0.8, 0.5, 0.1);
        stopStorm(player.getUniqueId());
        SnowStorm storm = new SnowStorm(player, deaths, chestplate.key().getKey());
        storms.put(player.getUniqueId(), storm);
        storm.runTaskTimer(plugin, 1L, 2L);
    }
}
