package net.rose.customPlugin.weapon.turtlearmor;

import net.rose.customPlugin.api.cooldown.CooldownBars;
import net.rose.customPlugin.limit.WeaponLimit;
import net.rose.customPlugin.spawn.AbilityZone;
import net.rose.customPlugin.weapon.turtlearmor.TurtleArmor.Piece;
import net.kyori.adventure.bossbar.BossBar;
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
 * The Turtle Shell armor's abilities.
 * <ul>
 *   <li>Helmet: no suffocation damage.</li>
 *   <li>Chestplate: Resistance I and Slowness I. With the full set on, Resistance I and no Slowness at all: Slowness
 *       from any source (potions, abilities, the Frost Spear...) is refused and any that is already there is removed.</li>
 *   <li>Leggings: a hit that leaves you below {@link TurtleArmor#LOW_HEALTH_HEARTS} hearts gives Turtle Master IV
 *       for a few seconds, then a long cooldown. With the full set on it gives the Resistance only, no Slowness.</li>
 *   <li>Boots: melee hits do extra damage while crawling or swimming.</li>
 * </ul>
 * A piece the weapon limit has disabled (the set goes over the player's weapon points) does nothing.
 *
 * <p>The chestplate's effects last forever and are checked once a second (and right after anything that can change
 * the armor), so nothing runs out and flickers. To make sure they can never stay behind, only the effect that looks
 * exactly like the chestplate's own (infinite, level I, ambient, no particles) is ever removed, and it is removed when
 * the armor comes off or stops working, when the player leaves, when they join (a crash can leave one saved), and when
 * the plugin shuts down. An effect that comes from anywhere else is never touched, except Slowness in the full set.
 */
public final class TurtleArmorListener implements Listener {

    private static final String TURTLE_ID = "turtle_shell";
    /** How often every player's effects are checked (1 second). */
    private static final int SWEEP_TICKS = 20;
    /** How often the full set's wearers are checked for Slowness that slipped in anyway (every other tick). */
    private static final int SLOWNESS_SWEEP_TICKS = 2;
    private static final int TURTLE_AMPLIFIER = 3;

    private final JavaPlugin plugin;
    private final TurtleArmor armor;
    private final WeaponLimit limit;
    private final CooldownBars cooldowns;
    private final BukkitTask sweep;
    private final BukkitTask slownessSweep;
    /** Players seen wearing the working full set at the last check: the only ones the fast Slowness sweep looks at. */
    private final Set<UUID> fullSetWearers = new HashSet<>();
    /** Players with a check already queued for the next tick, so a burst of clicks queues just one. */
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

    /** Stops the checks and takes the chestplate's effects off everyone (their effects are saved with them otherwise). */
    public void shutdown() {
        sweep.cancel();
        slownessSweep.cancel();
        queued.clear();
        fullSetWearers.clear();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            removeShellEffects(player);
        }
    }

    // ------------------------------------------------------------------------------------------------- what is worn

    /** Worn, and not disabled by the weapon limit. */
    private boolean active(Player player, Piece piece) {
        return armor.isWearing(player, piece) && !limit.disabledSlots(player).containsKey(piece.inventorySlot());
    }

    /** The whole set is worn and every piece is working. */
    private boolean activeSet(Player player) {
        if (!armor.isWearingSet(player)) return false;
        var disabled = limit.disabledSlots(player);
        for (Piece piece : Piece.values()) {
            if (disabled.containsKey(piece.inventorySlot())) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------------------------- the chestplate's effects

    private void sweepAll() {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            update(player);
        }
    }

    /**
     * Strips every Slowness off the full set's wearers, whatever gave it (the Turtle Master ability, a potion, a
     * weapon, another plugin). The event handler refuses it first; this catches anything that gets past it.
     */
    private void clearSlowness() {
        for (UUID id : fullSetWearers) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null && player.hasPotionEffect(PotionEffectType.SLOWNESS)) {
                player.removePotionEffect(PotionEffectType.SLOWNESS);
            }
        }
    }

    /** Checks the player once, on the next tick (the armor has been moved by then). */
    private void checkSoon(Player player) {
        if (!queued.add(player.getUniqueId())) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            queued.remove(player.getUniqueId());
            if (player.isOnline()) update(player);
        });
    }

    /** Puts the player's effects right: given while the chestplate works, taken away the moment it does not. */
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
            // The full set has no Slowness, from any source.
            if (player.hasPotionEffect(PotionEffectType.SLOWNESS)) player.removePotionEffect(PotionEffectType.SLOWNESS);
        } else {
            fullSetWearers.remove(player.getUniqueId());
            grant(player, PotionEffectType.SLOWNESS);
        }
    }

    /** Gives the infinite level I effect, unless the player already has that effect from somewhere (the chestplate's own or not). */
    private void grant(Player player, PotionEffectType type) {
        if (player.hasPotionEffect(type)) return;
        player.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION, 0, true, false, true));
    }

    /**
     * Whether the effect looks like one the chestplate gave: infinite, ambient, no particles. The level is not
     * checked, so an effect saved by an older version (or one that got a different level) can never be left behind.
     * No potion or ability in the plugin gives an infinite, ambient, particle-less effect.
     */
    private static boolean isShellEffect(PotionEffect effect) {
        return effect != null
                && effect.getDuration() == PotionEffect.INFINITE_DURATION
                && effect.isAmbient()
                && !effect.hasParticles();
    }

    /** Removes the chestplate's Resistance and Slowness, and only those (never a potion's or an ability's). */
    private void removeShellEffects(Player player) {
        removeIfShell(player, PotionEffectType.RESISTANCE);
        removeIfShell(player, PotionEffectType.SLOWNESS);
    }

    private static void removeIfShell(Player player, PotionEffectType type) {
        if (isShellEffect(player.getPotionEffect(type))) player.removePotionEffect(type);
    }

    /** Anything that can change what a player wears checks them on the next tick, so effects never linger or lag. */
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
        checkSoon(event.getPlayer()); // right-clicking armor equips it
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrop(PlayerDropItemEvent event) {
        checkSoon(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(PlayerItemBreakEvent event) {
        checkSoon(event.getPlayer());
    }

    /** An effect saved while the player was away (after a crash, say) is put right as soon as they are back. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        update(event.getPlayer()); // right away, so a leftover effect never shows for even a tick
        checkSoon(event.getPlayer());
    }

    /** Effects are saved with the player, so the chestplate's are taken off before they go. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        queued.remove(event.getPlayer().getUniqueId());
        fullSetWearers.remove(event.getPlayer().getUniqueId());
        removeShellEffects(event.getPlayer());
    }

    /** A kick or a crash-on-join path can skip the normal quit handling, so the effects are also removed here. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onKick(PlayerKickEvent event) {
        removeShellEffects(event.getPlayer());
    }

    /**
     * The full set can't be slowed: a Slowness potion (splashed on yourself too), an ability or anything else that
     * tries to give it is refused. The chestplate's own Slowness is never given while the set is complete, so this
     * can't cancel it.
     */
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

    // ---------------------------------------------------------------------------------------------------- abilities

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
        cooldowns.start(player, TURTLE_ID, "Turtle Shell", BossBar.Color.GREEN,
                TurtleArmor.TURTLE_COOLDOWN_SECONDS * 1000L);
        // The hit is still being applied: the effects go on once it is done.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.isDead()) return;
            int ticks = TurtleArmor.TURTLE_SECONDS * 20;
            // The chestplate's own effects step aside so the stronger ones replace them cleanly (nothing is left
            // hidden underneath to come back later), and are given again once these end.
            removeShellEffects(player);
            // The full set wears the shell without the Slowness: only Resistance.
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

    /** The crawling and swimming poses are the same pose in the game, so this covers both. */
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
