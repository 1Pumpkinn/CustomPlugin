package net.rose.customPlugin.weapon.crimsondaggers;

import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.PrimedAbility;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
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
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Crimson Daggers.
 * <ul>
 *   <li>Passive: slow, light hits.</li>
 *   <li>Offhand (F): readies a bleed that the next hit applies, see {@link BleedEffect}.</li>
 *   <li>Sneak + offhand: a barrage of slashes, see {@link FlurryEffect}.</li>
 *   <li>Visual: a second dagger is shown in the offhand, see {@link OffhandBlade}.</li>
 * </ul>
 */
public final class CrimsonDaggersListener extends AbilityListener<CrimsonDaggers> {

    /**
     * Total melee damage with the player's base 1 included, before enchantments. Also read by {@link CrimsonDaggers}.
     * Every weapon comes with Sharpness V (+3), so this is kept just above 0 (0 would mean "keep the sword's damage")
     * and a hit does about 3.
     */
    static final double MELEE_DAMAGE = 0.001;

    private static final String BLEED_ID = "crimson_daggers_bleed";
    private static final long BLEED_COOLDOWN_MS = 15_000;

    private static final String FLURRY_ID = "crimson_daggers_flurry";
    private static final long FLURRY_COOLDOWN_MS = 30_000;

    private final BleedEffect bleed;
    private final FlurryEffect flurry;
    private final OffhandBlade blade;
    private final PrimedAbility lacerate;

    public CrimsonDaggersListener(WeaponContext context, CrimsonDaggers weapon, BleedEffect bleed, FlurryEffect flurry,
                                  OffhandBlade blade) {
        super(context, weapon);
        this.bleed = bleed;
        this.flurry = flurry;
        this.blade = blade;
        this.lacerate = primedAbility(BLEED_ID, "Lacerate", BossBar.Color.RED, BLEED_COOLDOWN_MS);
    }

    /** F with the daggers in hand: ready the bleed. Sneaking: flurry. The swap itself is already cancelled. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (limitDisabled(player, EquipmentSlot.HAND)) return;
        if (sneaking) {
            flurry(player);
        } else if (lacerate.prime(player)) {
            player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RETURN, 0.8f, 1.6f);
        }
    }

    private void flurry(Player player) {
        if (!ready(player, FLURRY_ID)) return;
        if (!flurry.hasTarget(player)) return; // nobody in front, so no cooldown is spent

        flurry.start(player);
        startCooldown(player, FLURRY_ID, "Flurry", BossBar.Color.RED, FLURRY_COOLDOWN_MS);
    }

    /**
     * A readied bleed is spent by the next melee hit that lands. MONITOR, so cancelled hits don't count. Ability damage
     * (the flurry) is true damage that shows up as a melee hit too, so it is skipped.
     */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!lacerate.isPrimed(attacker)) return;
        if (TrueDamage.isTrueDamage(event.getEntity())) return;
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, event.getEntity())) return;
        // A hit stopped by a shield doesn't cut anyone: the bleed stays ready.
        if (event.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING)
                && event.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) < 0) return;

        lacerate.spend(attacker);
        bleed.start(attacker, (LivingEntity) event.getEntity());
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

    /**
     * The blade is never dropped or kept, and whatever it was hiding dies with the player like the rest of their items
     * (or stays in the offhand with keepInventory). HIGHEST, so a death another plugin cancelled is left alone.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBladeDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        event.getDrops().removeIf(blade::isBlade);
        if (blade.isBlade(player.getInventory().getItemInOffHand())) player.getInventory().setItemInOffHand(null);

        ItemStack hidden = blade.takeHidden(player);
        if (hidden == null) return;
        if (event.getKeepInventory()) {
            player.getInventory().setItemInOffHand(hidden);
        } else if (!hidden.containsEnchantment(Enchantment.VANISHING_CURSE)) {
            event.getDrops().add(hidden);
        }
    }

    /** The blade can't be put in an item frame or given to a mob. */
    @EventHandler(ignoreCancelled = true)
    public void onBladeUseOnEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND
                && blade.isBlade(event.getPlayer().getInventory().getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBladeArmorStand(PlayerArmorStandManipulateEvent event) {
        if (blade.isBlade(event.getPlayerItem())) event.setCancelled(true);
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
