package net.rose.customPlugin.weapon.crimsondaggers;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Aim;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Crimson Daggers.
 * <ul>
 *   <li>Passive: fast, light hits. The target's hit cooldown is shortened so the quick swings all land.</li>
 *   <li>Offhand (F): the target in front bleeds, see {@link BleedEffect}.</li>
 *   <li>Sneak + offhand: a barrage of slashes, see {@link FlurryEffect}.</li>
 *   <li>Visual: a second dagger is shown in the offhand, see {@link OffhandBlade}.</li>
 * </ul>
 */
public final class CrimsonDaggersListener extends AbilityListener<CrimsonDaggers> {

    /**
     * Total melee damage with the player's base 1 included. Also read by {@link CrimsonDaggers}. Every weapon comes with
     * Sharpness V (+3), so a hit is about 6: against a netherite sword's 11 at 1.6 swings a second, the daggers'
     * 3 a second come out about even, with the hits spread thinner.
     */
    static final double MELEE_DAMAGE = 3.0;

    private static final String BLEED_ID = "crimson_daggers_bleed";
    private static final long BLEED_COOLDOWN_MS = 15_000;
    private static final double BLEED_RANGE = 4.0;
    private static final double BLEED_RAY_SIZE = 0.6;
    private static final double BLEED_CONE_DEGREES = 45.0;

    private static final String FLURRY_ID = "crimson_daggers_flurry";
    private static final long FLURRY_COOLDOWN_MS = 30_000;

    /**
     * Vanilla ignores most of a second hit that lands inside the target's 10 tick hit cooldown. With 3 attacks per
     * second some swings would be wasted, so after a dagger hit the cooldown is cut to this many ticks.
     */
    private static final int TARGET_NO_DAMAGE_TICKS = 6;

    private final BleedEffect bleed;
    private final FlurryEffect flurry;
    private final OffhandBlade blade;

    public CrimsonDaggersListener(WeaponContext context, CrimsonDaggers weapon, BleedEffect bleed, FlurryEffect flurry,
                                  OffhandBlade blade) {
        super(context, weapon);
        this.bleed = bleed;
        this.flurry = flurry;
        this.blade = blade;
    }

    /** F with the daggers in hand: bleed. Sneaking: flurry. The swap itself is already cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (sneaking) {
            flurry(player);
        } else {
            lacerate(player);
        }
    }

    private void lacerate(Player player) {
        if (!ready(player, BLEED_ID)) return;

        LivingEntity target = Aim.lookedAtOrNear(player, BLEED_RANGE, BLEED_RAY_SIZE, BLEED_CONE_DEGREES);
        if (target == null) return; // nobody to cut, so no cooldown is spent

        player.swingMainHand();
        bleed.start(player, target);
        startCooldown(player, BLEED_ID, "Lacerate", BossBar.Color.RED, BLEED_COOLDOWN_MS);
    }

    private void flurry(Player player) {
        if (!ready(player, FLURRY_ID)) return;
        if (!flurry.hasTarget(player)) return; // nobody in front, so no cooldown is spent

        flurry.start(player);
        startCooldown(player, FLURRY_ID, "Flurry", BossBar.Color.RED, FLURRY_COOLDOWN_MS);
    }

    /**
     * Passive: MONITOR, so only a hit that really landed counts. Ability damage (the bleed, the flurry) is true damage
     * dealt with the player as attacker and shows up as a melee hit too: it must not touch the hit cooldown.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (TrueDamage.isTrueDamage(event.getEntity())) return;
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, event.getEntity())) return;

        LivingEntity victim = (LivingEntity) event.getEntity();
        // The event fires before the vanilla hit cooldown is started, so shorten it one tick later.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (victim.isValid() && victim.getNoDamageTicks() > TARGET_NO_DAMAGE_TICKS) {
                victim.setNoDamageTicks(TARGET_NO_DAMAGE_TICKS);
            }
        });
    }

    @Override
    protected void onWeaponDropped(Player player) {
        flurry.forget(player);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        flurry.forget(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        flurry.forget(player);
        bleed.forget(player);
    }

    // ------------------------------------------------------------ Offhand blade

    /** Whether the player should have the second dagger in the offhand: daggers in the main hand and not disabled. */
    public boolean wantsBlade(Player player) {
        return weapon.isWeapon(player.getInventory().getItemInMainHand())
                && !limitDisabled(player, EquipmentSlot.HAND);
    }

    /** Re-checks the blade a tick later, once whatever moved the daggers (a click, a pickup, a scroll) is done. */
    private void syncSoon(Player player) {
        plugin.getServer().getScheduler().runTask(plugin, () -> blade.sync(player));
    }

    @EventHandler
    public void onBladeHeld(PlayerItemHeldEvent event) {
        syncSoon(event.getPlayer());
    }

    @EventHandler
    public void onBladeJoin(PlayerJoinEvent event) {
        syncSoon(event.getPlayer()); // also removes a blade left behind by a crash
    }

    /** The blade never stays on a player who leaves, so it is never saved with them. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onBladeQuit(PlayerQuitEvent event) {
        blade.clear(event.getPlayer());
    }

    /** The blade is never dropped and never kept on respawn (keepInventory included). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBladeDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(blade::isBlade);
        blade.clear(event.getEntity());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBladeDrop(PlayerDropItemEvent event) {
        if (blade.isBlade(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            return;
        }
        syncSoon(event.getPlayer()); // the daggers themselves may have been dropped
    }

    @EventHandler
    public void onBladePickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) syncSoon(player);
    }

    /** The blade can't be moved: not picked up, shift-clicked, swapped with F or a number key. */
    @EventHandler(ignoreCancelled = true)
    public void onBladeClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        boolean touchesBlade = blade.isBlade(event.getCurrentItem()) || blade.isBlade(event.getCursor());
        if (event.getClick() == ClickType.SWAP_OFFHAND) {
            touchesBlade |= blade.isBlade(player.getInventory().getItemInOffHand());
        }
        if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            touchesBlade |= blade.isBlade(player.getInventory().getItem(event.getHotbarButton()));
        }
        if (touchesBlade) event.setCancelled(true);
        syncSoon(player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBladeDrag(InventoryDragEvent event) {
        if (blade.isBlade(event.getOldCursor())) event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player player) syncSoon(player);
    }

    /**
     * F with the blade in the offhand but not the daggers in the main hand would swap the blade into the main hand.
     * With the daggers in the main hand the weapon's own F handler (in the base class) takes the press instead.
     */
    @EventHandler(ignoreCancelled = true)
    public void onBladeSwap(PlayerSwapHandItemsEvent event) {
        if (weapon.isWeapon(event.getOffHandItem())) return; // the daggers are in the main hand: F is an ability
        if (blade.isBlade(event.getMainHandItem()) || blade.isBlade(event.getOffHandItem())) {
            event.setCancelled(true);
            syncSoon(event.getPlayer());
        }
    }
}
