package net.rose.customplugin.api;

import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.damage.DeathMessages;
import net.rose.customplugin.api.damage.TrueDamage;
import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.NamespacedKey;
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
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Base class for a weapon's listener. It already does what every weapon listener needs:
 * <ul>
 *   <li>the offhand key (F) with the weapon in the main hand calls {@link #onOffhand} and cancels the swap; if that
 *       did nothing (no cooldown started, nothing primed) and the offhand holds another custom weapon, that weapon's
 *       {@link #onOffhand} runs instead;</li>
 *   <li>cooldown boss bars are hidden on quit and restored on join ({@link #onPlayerJoin} runs after that);</li>
 *   <li>every {@link PrimedAbility} made with {@link #primedAbility} is cancelled when the weapon is dropped or the
 *       player dies, and forgotten when they quit;</li>
 *   <li>{@link #onPlayerDeath} and {@link #onPlayerQuit} let a weapon clear its own per-player state.</li>
 * </ul>
 * <p>Melee hits go to {@link #onMeleeHit}, arrow hits to {@link #onArrowHit}. Add your own {@code @EventHandler} methods for anything else (shots,
 * right-clicks).
 *
 * <p>Per-player state: keep it in a map keyed by UUID and remove the entry in {@link #onPlayerQuit} (and
 * {@link #onPlayerDeath} where it should not survive death). Anything that is not cleared there leaks.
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
        // The weapon's own view of the cooldowns: every ability it starts also counts as the player having used it.
        this.cooldowns = context.cooldowns().tracking((player, id) -> context.lastUsed().record(player, weapon, id));
        this.deaths = context.deaths();
        this.weapon = weapon;
        this.router = context.offhand();
        this.router.register(this);
    }

    /**
     * F pressed with the weapon in the main hand (or in the offhand, when the main-hand weapon could not use it).
     * The swap is cancelled for you. An ability that ran must start a cooldown or prime itself, which is how the
     * offhand weapon knows to stay out of it; call {@link #markOffhandUsed} if the press was spent on something else.
     */
    protected void onOffhand(Player player, boolean sneaking) {
    }

    /** Marks the F press as used, for a weapon that spent it without starting a cooldown (e.g. counting taps). */
    protected final void markOffhandUsed(Player player) {
        cooldowns.recordUse(player);
    }

    /** Marks {@code victim}'s death as this weapon's doing, so the kill shows one of its death messages. */
    protected final void markDeath(LivingEntity victim, Player killer) {
        deaths.mark(victim, killer, weapon);
    }

    /**
     * A melee hit with this weapon landed: a swing (not a sweep) from the main hand, on a target abilities may affect,
     * with the weapon not disabled. Runs at MONITOR on hits that were not cancelled, so don't change the event.
     * A hit stopped by a shield still gets here.
     */
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
    }

    /**
     * An arrow (or trident) a player shot hit a target abilities may affect. This is <em>any</em> such arrow, so check
     * your own tag on {@code arrow} first. Runs at MONITOR on hits that were not cancelled.
     */
    protected void onArrowHit(Player shooter, LivingEntity victim, AbstractArrow arrow, EntityDamageByEntityEvent event) {
    }

    /** Whether ability (true) damage dealt while holding the weapon also counts as a melee hit. Default false. */
    protected boolean abilityDamageCounts() {
        return false;
    }

    /** Whether F with the weapon in hand is used by this weapon (and so cancelled). Default true. */
    protected boolean usesOffhand() {
        return true;
    }

    /** The player joined. Cooldown boss bars are already restored; use this to show anything else the weapon needs. */
    protected void onPlayerJoin(Player player) {
    }

    /** The weapon was dropped. Primed abilities are already cancelled; use this to clear anything else it had going. */
    protected void onWeaponDropped(Player player) {
    }

    /**
     * The weapon left the player's hands for good without being dropped (the Mimic Wand turned back, say): the same
     * clean-up as dropping it. Called through {@link OffhandRouter#weaponReleased}.
     */
    final void release(Player player) {
        for (PrimedAbility ability : primedAbilities) ability.cancel(player);
        onWeaponDropped(player);
    }

    /** The player died: clear anything that should not survive death (primed state, stored charge). */
    protected void onPlayerDeath(Player player) {
    }

    /** The player left: clear their per-player state. Cooldowns are handled for you. */
    protected void onPlayerQuit(Player player) {
    }

    /** Whether the weapon limit has disabled the weapon in this hand: its passives must not run either. */
    protected final boolean limitDisabled(Player player, EquipmentSlot hand) {
        return router.isDisabledIn(player, hand);
    }

    /**
     * For a two-handed weapon: while {@code busy} is true for a player, the offhand item can't be used (right-click,
     * blocks, entities, eating or drinking). Call it once, in the constructor. F is separate: override
     * {@link #onOffhand} and {@link #markOffhandUsed} to spend the press.
     */
    protected final void denyOffhandWhile(Predicate<Player> busy) {
        plugin.getServer().getPluginManager().registerEvents(new OffhandDenial(busy), plugin);
    }

    /** True if the player holds this weapon in the main hand and the weapon limit has not disabled it. */
    protected final boolean wields(Player player) {
        return router.wields(player, weapon);
    }

    /** A key in this plugin's namespace, for tagging arrows, entities or items. */
    protected final NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }

    /** True while the ability is on cooldown. The cooldown boss bar already shows the time left, so no message is needed. */
    protected final boolean onCooldown(Player player, String cooldownId) {
        return cooldowns.isOnCooldown(player, cooldownId);
    }

    /**
     * An ability armed first and spent by the next hit, shot or throw (see {@link PrimedAbility}). Make it in the
     * constructor; its lifecycle (drop, death, quit) is handled by this class.
     */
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
        if (AbilityZone.contains(player)) return; // abilities are off in the spawn zone
        boolean sneaking = player.isSneaking();

        int before = cooldowns.useCount(player);
        onOffhand(player, sneaking);
        if (cooldowns.useCount(player) != before) return; // the main-hand weapon used its ability

        // It could not (on cooldown...): the weapon in the offhand gets the key.
        if (router.isOffhandBlocked(player)) return;
        AbilityListener<?> other = router.listenerHolding(player.getInventory().getItemInOffHand(), this);
        if (other != null && other.usesOffhand()) other.onOffhand(player, sneaking);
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

    /** Dropping the weapon cancels anything armed, so no boss bar is left behind. */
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

    /** The handlers behind {@link #denyOffhandWhile}. All LOWEST, so it is decided before weapons' abilities run. */
    private static final class OffhandDenial implements Listener {

        private final Predicate<Player> busy;

        private OffhandDenial(Predicate<Player> busy) {
            this.busy = busy;
        }

        /**
         * Stops a shield, a bow, food, a block or another weapon's right-click ability (those read the same event,
         * and check that the use was not denied).
         */
        @EventHandler(priority = EventPriority.LOWEST)
        public void onUse(PlayerInteractEvent event) {
            if (event.getHand() != EquipmentSlot.OFF_HAND) return;
            if (busy.test(event.getPlayer())) event.setUseItemInHand(Event.Result.DENY);
        }

        /** Eating or drinking from the offhand, if it somehow got started. */
        @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
        public void onConsume(PlayerItemConsumeEvent event) {
            if (event.getHand() != EquipmentSlot.OFF_HAND) return;
            if (busy.test(event.getPlayer())) event.setCancelled(true);
        }

        /** Name tags, leads, feeding and the like with the offhand item. */
        @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
        public void onUseOnEntity(PlayerInteractEntityEvent event) {
            if (event.getHand() != EquipmentSlot.OFF_HAND) return;
            if (busy.test(event.getPlayer())) event.setCancelled(true);
        }
    }
}
