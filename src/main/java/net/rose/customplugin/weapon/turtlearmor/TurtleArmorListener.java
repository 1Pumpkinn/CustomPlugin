package net.rose.customplugin.weapon.turtlearmor;

import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.feature.limit.WeaponLimit;
import net.rose.customplugin.feature.spawn.AbilityZone;
import net.rose.customplugin.weapon.turtlearmor.TurtleArmor.Piece;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * <ul>
 *   <li>Helmet: no suffocation.</li>
 *   <li>Chestplate: Resistance I and Slowness I. Full set: no Slowness from any source.</li>
 *   <li>Leggings: below {@link TurtleArmor#LOW_HEALTH_HEARTS} hearts, Turtle Master IV (Resistance only with the full
 *       set), long cooldown.</li>
 *   <li>Boots: extra melee damage while crawling or swimming.</li>
 * </ul>
 * Weapon-limit disabled pieces do nothing.
 *
 * <p>Chestplate effects are infinite and rechecked every second. Only infinite, ambient, particle-less effects are
 * removed, so other effects are untouched (except Slowness with the full set).
 */
public final class TurtleArmorListener implements Listener {

    private static final String TURTLE_ID = "turtle_shell";
    /** Effect check interval (1s). */
    private static final int SWEEP_TICKS = 20;
    /** Full-set Slowness check interval. */
    private static final int SLOWNESS_SWEEP_TICKS = 2;
    private static final int TURTLE_AMPLIFIER = 3;

    private final JavaPlugin plugin;
    private final TurtleArmor armor;
    private final WeaponLimit limit;
    private final CooldownBars cooldowns;
    private final BukkitTask sweep;
    private final BukkitTask slownessSweep;
    /** Full-set wearers for the fast check. */
    private final Set<UUID> fullSetWearers = new HashSet<>();
    /** Players with a queued check. */
    private final Set<UUID> queued = new HashSet<>();

    public TurtleArmorListener(JavaPlugin plugin, TurtleArmor armor, WeaponLimit limit, CooldownBars cooldowns) {
        this.plugin = plugin;
        this.armor = armor;
        this.limit = limit;
        this.cooldowns = cooldowns;
        this.sweep = plugin.getServer().getScheduler().runTaskTimer(plugin, this::sweepAll, SWEEP_TICKS, SWEEP_TICKS);
        this.slownessSweep = plugin.getServer().getScheduler().runTaskTimer(plugin, this::clearSlowness,
                SLOWNESS_SWEEP_TICKS, SLOWNESS_SWEEP_TICKS);
    }

    /** Stops checks and removes effects. */
    public void shutdown() {
        sweep.cancel();
        slownessSweep.cancel();
        queued.clear();
        fullSetWearers.clear();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            removeShellEffects(player);
        }
    }

    /** Worn and not disabled. */
    private boolean active(Player player, Piece piece) {
        return armor.isWearing(player, piece) && !limit.disabledSlots(player).containsKey(piece.inventorySlot());
    }

    /** Full set active. */
    private boolean activeSet(Player player) {
        if (!armor.isWearingSet(player)) return false;
        var disabled = limit.disabledSlots(player);
        for (Piece piece : Piece.values()) {
            if (disabled.containsKey(piece.inventorySlot())) return false;
        }
        return true;
    }

    private void sweepAll() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            update(player);
        }
    }

    /** Removes Slowness that got past the event handler. */
    private void clearSlowness() {
        for (UUID id : fullSetWearers) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null && player.hasPotionEffect(PotionEffectType.SLOWNESS)) {
                player.removePotionEffect(PotionEffectType.SLOWNESS);
            }
        }
    }

    /** Checks next tick, after armor moves. */
    private void checkSoon(Player player) {
        if (!queued.add(player.getUniqueId())) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            queued.remove(player.getUniqueId());
            if (player.isOnline()) update(player);
        });
    }

    /** Adds or removes chestplate effects. */
    private void update(Player player) {
        boolean on = player.isValid() && !player.isDead()
                && active(player, Piece.CHESTPLATE) && !AbilityZone.contains(player);
        if (!on) {
            fullSetWearers.remove(player.getUniqueId());
            removeShellEffects(player);
            return;
        }
        grant(player, PotionEffectType.RESISTANCE);
        if (activeSet(player)) {
            fullSetWearers.add(player.getUniqueId());
            // full set blocks all Slowness
            if (player.hasPotionEffect(PotionEffectType.SLOWNESS)) player.removePotionEffect(PotionEffectType.SLOWNESS);
        } else {
            fullSetWearers.remove(player.getUniqueId());
            grant(player, PotionEffectType.SLOWNESS);
        }
    }

    /** Adds the infinite effect unless already present. */
    private void grant(Player player, PotionEffectType type) {
        if (player.hasPotionEffect(type)) return;
        player.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION, 0, true, false, true));
    }

    /** Matches chestplate effects. Level isn't checked so older ones are still removed. */
    private static boolean isShellEffect(PotionEffect effect) {
        return effect != null
                && effect.getDuration() == PotionEffect.INFINITE_DURATION
                && effect.isAmbient()
                && !effect.hasParticles();
    }

    /** Removes only the chestplate's effects. */
    private void removeShellEffects(Player player) {
        removeIfShell(player, PotionEffectType.RESISTANCE);
        removeIfShell(player, PotionEffectType.SLOWNESS);
    }

    private static void removeIfShell(Player player, PotionEffectType type) {
        if (isShellEffect(player.getPotionEffect(type))) player.removePotionEffect(type);
    }

    /** Recheck after armor changes. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) checkSoon(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player) checkSoon(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        checkSoon(event.getPlayer()); // right-click equips armor
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrop(PlayerDropItemEvent event) {
        checkSoon(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(PlayerItemBreakEvent event) {
        checkSoon(event.getPlayer());
    }

    /** Clears leftover effects on join. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        update(event.getPlayer()); // no flash of leftover effects
        checkSoon(event.getPlayer());
    }

    /** Remove before effects are saved. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        queued.remove(event.getPlayer().getUniqueId());
        fullSetWearers.remove(event.getPlayer().getUniqueId());
        removeShellEffects(event.getPlayer());
    }

    /** Also clean up on kick. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onKick(PlayerKickEvent event) {
        removeShellEffects(event.getPlayer());
    }

    /** Full set refuses all Slowness. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        PotionEffect incoming = event.getNewEffect();
        if (incoming == null || incoming.getType() != PotionEffectType.SLOWNESS) return;
        if (event.getAction() != EntityPotionEffectEvent.Action.ADDED
                && event.getAction() != EntityPotionEffectEvent.Action.CHANGED) {
            return;
        }
        if (AbilityZone.contains(player) || !activeSet(player)) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSuffocate(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.SUFFOCATION) return;
        if (event.getEntity() instanceof Player player
                && active(player, Piece.HELMET)
                && !AbilityZone.contains(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        double remaining = player.getHealth() - event.getFinalDamage();
        if (remaining <= 0.0 || remaining >= TurtleArmor.LOW_HEALTH_HEARTS * 2.0) return;
        if (!active(player, Piece.LEGGINGS)
                || AbilityZone.contains(player)
                || cooldowns.isOnCooldown(player, TURTLE_ID)) {
            return;
        }
        cooldowns.start(player, TURTLE_ID, "Turtle Shell",
                TurtleArmor.TURTLE_COOLDOWN_SECONDS * 1000L);
        // apply after the hit
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.isDead()) return;
            int ticks = TurtleArmor.TURTLE_SECONDS * 20;
            // remove chestplate effects so the stronger ones
            // replace them; re-added later
            removeShellEffects(player);
            // full set: Resistance only
            if (!activeSet(player)) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, TURTLE_AMPLIFIER));
            }
            player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, TURTLE_AMPLIFIER));
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_TURTLE, 1.0f, 0.8f);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) update(player);
            }, ticks + 2L);
        });
    }

    /** Crawling and swimming share a pose. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player player)
                || player.getPose() != Pose.SWIMMING
                || !active(player, Piece.BOOTS)
                || AbilityZone.contains(player)) {
            return;
        }
        event.setDamage(event.getDamage() + TurtleArmor.BOOTS_BONUS_DAMAGE);
    }
}
