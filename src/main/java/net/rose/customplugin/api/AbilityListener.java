package net.rose.customplugin.api;

import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Base class for weapon listeners. It handles:
 * <ul>
 *   <li>F: calls {@link #onOffhand} and cancels the swap, falling back to the offhand weapon if nothing happened.</li>
 *   <li>Crouch + F: swaps hands if the main-hand weapon has no crouch ability ({@link #hasSneakAbility}).</li>
 *   <li>Cooldown bars on join and quit.</li>
 *   <li>Clearing each {@link PrimedAbility} on drop, death and quit.</li>
 * </ul>
 * Add your own {@code @EventHandler}s for anything else.
 *
 * <p>Remove per-player state in {@link #onPlayerQuit} (and {@link #onPlayerDeath} if needed) or it leaks.
 */
public abstract class AbilityListener<W extends CustomWeapon> implements Listener {

    protected final JavaPlugin plugin;
    protected final CooldownBars cooldowns;
    protected final DeathMessages deaths;
    protected final W weapon;
    private final OffhandRouter router;
    private final List<PrimedAbility> primedAbilities = new ArrayList<>();

    protected AbilityListener(WeaponContext context, W weapon) {
        this.plugin = context.plugin();
        // Cooldowns started through this also count as using the weapon.
        this.cooldowns = context.cooldowns().forWeapon(weapon).tracking((player, id) -> context.lastUsed().record(player, weapon, id));
        this.deaths = context.deaths();
        this.weapon = weapon;
        this.router = context.offhand();
        this.router.register(this);
    }

    /**
     * F pressed (main hand, or offhand if the main weapon didn't use it). Start a cooldown, prime, or call
     * {@link #markOffhandUsed} so the offhand weapon stays out of it.
     */
    protected void onOffhand(Player player, boolean sneaking) {
    }

    /** For presses that don't start a cooldown. */
    protected final void markOffhandUsed(Player player) {
        cooldowns.recordUse(player);
    }

    /** Credits a death to this weapon for its death message. */
    protected final void markDeath(LivingEntity victim, Player killer) {
        deaths.mark(victim, killer, weapon);
    }

    /**
     * Main-hand melee hit on a valid target (no sweeps). MONITOR, so don't change the event. Shield-blocked hits
     * still arrive.
     */
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
    }

    /** Any player arrow or trident hit on a valid target, so check your own tag. MONITOR. */
    protected void onArrowHit(Player shooter, LivingEntity victim, AbstractArrow arrow, EntityDamageByEntityEvent event) {
    }

    /** Whether true damage also counts as a melee hit. */
    protected boolean abilityDamageCounts() {
        return false;
    }

    /** Whether F is used (and cancelled). */
    protected boolean usesOffhand() {
        return true;
    }

    /** Whether crouch + F is an ability of its own. If not, it moves the weapon to the offhand. */
    protected boolean hasSneakAbility() {
        return false;
    }

    /** Cooldown bars are already restored. */
    protected void onPlayerJoin(Player player) {
    }

    /** Primed abilities are already cancelled. */
    protected void onWeaponDropped(Player player) {
    }

    /** Same cleanup as a drop, for weapons removed another way (e.g. Mimic reverting). */
    final void release(Player player) {
        for (PrimedAbility ability : primedAbilities) ability.cancel(player);
        onWeaponDropped(player);
    }

    /** Clear state that shouldn't survive death. */
    protected void onPlayerDeath(Player player) {
    }

    /** Clear per-player state. */
    protected void onPlayerQuit(Player player) {
    }

    /** Whether the weapon limit disabled this hand. */
    protected final boolean limitDisabled(Player player, EquipmentSlot hand) {
        return router.isDisabledIn(player, hand);
    }

    /**
     * For two-handed weapons: blocks offhand use while {@code busy}. Call once in the constructor. F is handled
     * separately via {@link #onOffhand}.
     */
    protected final void denyOffhandWhile(Predicate<Player> busy) {
        plugin.getServer().getPluginManager().registerEvents(new OffhandDenial(busy), plugin);
    }

    /** Holding this weapon in the main hand and not disabled. */
    protected final boolean wields(Player player) {
        return router.wields(player, weapon);
    }

    /** Key in this plugin's namespace. */
    protected final NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }

    /** Whether on cooldown; the boss bar shows time left. */
    protected final boolean onCooldown(Player player, String cooldownId) {
        return cooldowns.isOnCooldown(player, cooldownId);
    }

    /** Creates a {@link PrimedAbility} managed by this class. Call in the constructor. */
    protected final PrimedAbility primedAbility(String id, String label, long cooldownMs) {
        PrimedAbility ability = new PrimedAbility(cooldowns, id, label, cooldownMs);
        primedAbilities.add(ability);
        return ability;
    }

    protected final void startCooldown(Player player, String cooldownId, String label, long durationMs) {
        cooldowns.start(player, cooldownId, label, durationMs);
    }

    @EventHandler(ignoreCancelled = true)
    public final void onSwapHand(PlayerSwapHandItemsEvent event) {
        if (!usesOffhand()) return;
        Player player = event.getPlayer();
        if (!weapon.isWeapon(player.getInventory().getItemInMainHand())) return;

        event.setCancelled(true);
        boolean sneaking = player.isSneaking();
        if (sneaking && !hasSneakAbility()) {
            swapHands(player);
            return;
        }
        if (AbilityZone.contains(player)) return; // no abilities in spawn

        cooldowns.capture(player);
        int before = cooldowns.useCount(player);
        onOffhand(player, sneaking);
        if (cooldowns.useCount(player) != before) return; // main-hand weapon used its ability

        // otherwise the offhand weapon gets F
        if (router.isOffhandBlocked(player)) return;
        AbilityListener<?> other = router.listenerHolding(player.getInventory().getItemInOffHand(), this);
        if (other != null && other.usesOffhand()) {
            other.cooldowns.capture(player);
            other.onOffhand(player, sneaking);
        }
    }

    /** The swap F would have done. Placeholders are removed first, so they never reach the main hand. */
    private static void swapHands(Player player) {
        OffhandCover.uncover(player);
        PlayerInventory inventory = player.getInventory();
        ItemStack main = inventory.getItemInMainHand();
        inventory.setItemInMainHand(inventory.getItemInOffHand());
        inventory.setItemInOffHand(main);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 1.0f, 1.2f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public final void onWeaponHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (!wields(attacker)) return;
        if (!abilityDamageCounts() && TrueDamage.isTrueDamage(victim)) return;
        if (!Targets.canTarget(attacker, victim)) return;
        onMeleeHit(attacker, victim, event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public final void onShotHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof AbstractArrow arrow)) return;
        if (!(arrow.getShooter() instanceof Player shooter)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (!Targets.canTarget(shooter, victim)) return;
        onArrowHit(shooter, victim, arrow, event);
    }

    @EventHandler
    public final void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        cooldowns.resume(player);
        onPlayerJoin(player);
    }

    /** Dropping cancels primed abilities. */
    @EventHandler(ignoreCancelled = true)
    public final void onDrop(PlayerDropItemEvent event) {
        if (!weapon.isWeapon(event.getItemDrop().getItemStack())) return;
        Player player = event.getPlayer();
        for (PrimedAbility ability : primedAbilities) ability.cancel(player);
        onWeaponDropped(player);
    }

    @EventHandler
    public final void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        for (PrimedAbility ability : primedAbilities) ability.cancel(player);
        onPlayerDeath(player);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public final void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        for (PrimedAbility ability : primedAbilities) ability.forget(player);
        onPlayerQuit(player);
        cooldowns.hideAll(player);
    }

    /** Handlers for {@link #denyOffhandWhile}, LOWEST so they run first. */
    private static final class OffhandDenial implements Listener {

        private final Predicate<Player> busy;

        private OffhandDenial(Predicate<Player> busy) {
            this.busy = busy;
        }

        /** Blocks offhand right-click use. */
        @EventHandler(priority = EventPriority.LOWEST)
        public void onUse(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.OFF_HAND) return;
            if (busy.test(event.getPlayer())) event.setUseItemInHand(Event.Result.DENY);
        }

        /** Offhand eating and drinking. */
        @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
        public void onConsume(PlayerItemConsumeEvent event) {
            if (event.getHand() != EquipmentSlot.OFF_HAND) return;
            if (busy.test(event.getPlayer())) event.setCancelled(true);
        }

        /** Offhand use on entities. */
        @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
        public void onUseOnEntity(PlayerInteractEntityEvent event) {
            if (event.getHand() != EquipmentSlot.OFF_HAND) return;
            if (busy.test(event.getPlayer())) event.setCancelled(true);
        }
    }
}
