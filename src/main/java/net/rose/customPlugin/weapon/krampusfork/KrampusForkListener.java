package net.rose.customPlugin.weapon.krampusfork;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import net.kyori.adventure.bossbar.BossBar;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.PrimedAbility;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.damage.TrueDamage;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Krampus Fork.
 * <ul>
 *   <li>Offhand (F): primes the next hit on a player. That hit locks one random item in the target's hotbar (only
 *       the nine hotbar slots, never the rest of the inventory) for {@link KrampusFork#LOCK_SECONDS} seconds: they
 *       can't use, place, eat, throw, shoot, swing, move or drop it.</li>
 *   <li>Passive: a melee hit drains {@link KrampusFork#EXTRA_ARMOR_WEAR} extra durability from every piece of armor
 *       the target is wearing.</li>
 * </ul>
 */
public final class KrampusForkListener extends AbilityListener<KrampusFork> {

    private static final long LOCK_COOLDOWN_MS = 25_000;

    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final HotbarLocks locks;
    private final KrampusForkVisual visual;
    private final PrimedAbility lock;

    public KrampusForkListener(WeaponContext context, KrampusFork fork, HotbarLocks locks, KrampusForkVisual visual) {
        super(context, fork);
        this.locks = locks;
        this.visual = visual;
        this.lock = primedAbility("krampus_lock", "Krampus Lock", BossBar.Color.RED, LOCK_COOLDOWN_MS);
    }

    // ------------------------------------------------------------------ The fork's own abilities

    /** F with the fork in hand arms the next hit. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (lock.prime(player)) player.playSound(player.getLocation(), Sound.BLOCK_CHAIN_PLACE, 0.8f, 0.7f);
    }

    /** MONITOR, so only a hit that really landed spends the charge or wears armor. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (TrueDamage.isTrueDamage(victim)) return; // another ability's damage, not a stab
        if (!weapon.isWeapon(attacker.getInventory().getItemInMainHand())) return;
        if (limitDisabled(attacker, EquipmentSlot.HAND)) return;
        if (!Targets.isValidTarget(attacker, victim)) return;
        if (AbilityZone.blocks(attacker, victim)) return;

        // Passive: the armor wears down faster, whether or not the lock is armed.
        if (!victim.isDead()) drainArmor(victim);

        // Ability: the next hit on a player locks one of their hotbar items.
        if (victim instanceof Player target && lock.isPrimed(attacker)) {
            int slot = randomHotbarSlot(target);
            if (slot < 0) return; // nothing in their hotbar to lock: keep the charge for the next hit
            lock.spend(attacker);
            locks.lock(target, slot, KrampusFork.LOCK_SECONDS);
            target.getWorld().playSound(target.getLocation(), Sound.ENTITY_IRON_GOLEM_REPAIR, 0.8f, 0.6f);
        } else if (victim instanceof Mannequin dummy && lock.isPrimed(attacker)) {
            // A mannequin has no hotbar: the item in its hand is the one that gets locked.
            if (!locks.lockMannequin(dummy, KrampusFork.LOCK_SECONDS)) return;
            lock.spend(attacker);
            dummy.getWorld().playSound(dummy.getLocation(), Sound.ENTITY_IRON_GOLEM_REPAIR, 0.8f, 0.6f);
        }
    }

    /** A random non-empty hotbar slot (0-8) of the player, or -1 if the whole hotbar is empty. */
    private static int randomHotbarSlot(Player player) {
        List<Integer> filled = new ArrayList<>();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item != null && !item.getType().isAir()) filled.add(slot);
        }
        if (filled.isEmpty()) return -1;
        return filled.get(ThreadLocalRandom.current().nextInt(filled.size()));
    }

    /**
     * Takes {@link KrampusFork#EXTRA_ARMOR_WEAR} durability from each worn piece. Unbreakable pieces and items
     * without durability are left alone; a piece that runs out breaks.
     */
    private static void drainArmor(LivingEntity victim) {
        EntityEquipment equipment = victim.getEquipment();
        if (equipment == null) return;

        for (EquipmentSlot slot : ARMOR) {
            ItemStack piece = equipment.getItem(slot);
            if (piece.getType().isAir()) continue;
            ItemMeta meta = piece.getItemMeta();
            if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) continue;
            int max = damageable.hasMaxDamage() ? damageable.getMaxDamage() : piece.getType().getMaxDurability();
            if (max <= 0) continue;

            int worn = damageable.getDamage() + KrampusFork.EXTRA_ARMOR_WEAR;
            if (worn >= max) {
                equipment.setItem(slot, null);
                victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 1f);
            } else {
                damageable.setDamage(worn);
                piece.setItemMeta(damageable);
                equipment.setItem(slot, piece);
            }
        }
    }

    // ------------------------------------------------------------------ What a locked item can't do
    //
    // LOWEST, so the other weapons' handlers (which skip cancelled events) never see the use either.

    /** Right/left click with the locked item in hand does nothing (blocks still open and press). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (!locks.holdingLocked(player)) return;

        event.setUseItemInHand(Event.Result.DENY);
        Action action = event.getAction();
        if (action == Action.RIGHT_CLICK_AIR || action == Action.LEFT_CLICK_AIR) event.setCancelled(true);
        locks.denied(player);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() == EquipmentSlot.HAND && deny(event.getPlayer())) event.setCancelled(true);
    }

    /** The locked item can't be swung at anything. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSwing(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && event.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        if (deny(attacker)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (deny(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event.getHand() == EquipmentSlot.HAND && deny(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (event.getHand() == EquipmentSlot.HAND && deny(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (event.getHand() == EquipmentSlot.HAND && deny(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (event.getHand() == EquipmentSlot.HAND && deny(event.getPlayer())) event.setCancelled(true);
    }

    /** Bows and crossbows. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (event.getEntity() instanceof Player player && event.getHand() == EquipmentSlot.HAND && deny(player)) {
            event.setCancelled(true);
        }
    }

    /** Snowballs, pearls, potions, wind charges... */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onLaunch(PlayerLaunchProjectileEvent event) {
        Player player = event.getPlayer();
        if (player.getInventory().getItemInMainHand().isSimilar(event.getItemStack()) && deny(player)) {
            event.setCancelled(true);
        }
    }

    /** Thrown tridents (the fork itself, the Tempest Trident, the Harpoon...). */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTridentThrow(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        if (!(thrown.getShooter() instanceof Player player)) return;
        if (player.getInventory().getItemInMainHand().isSimilar(thrown.getItemStack()) && deny(player)) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ A thrown fork's model

    /** Every throw of the fork is drawn with the fork model; the trident entity still flies and hits as usual. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThrown(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        if (!(thrown.getShooter() instanceof Player)) return;
        if (!weapon.isWeapon(thrown.getItemStack())) return;
        visual.attach(thrown);
    }

    /**
     * A fork lying in the world when its chunk loads (or the server starts) is hidden by the last session, so it
     * gets its model back. One tick later, because entities can't be added while the chunk is still loading.
     */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (!(entity instanceof Trident trident) || !weapon.isWeapon(trident.getItemStack())) continue;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (trident.isValid() && !visual.isAttached(trident)) visual.attach(trident);
            });
        }
    }

    /** F would move the locked item to the offhand, where it could be used. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (deny(event.getPlayer())) event.setCancelled(true);
    }

    /** Dropping it and picking it up again would shake the lock off. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDropLocked(PlayerDropItemEvent event) {
        if (deny(event.getPlayer())) event.setCancelled(true);
    }

    /** The locked slot can't be emptied, swapped or sent to the offhand from an inventory either. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int locked = locks.slotOf(player);
        if (locked < 0) return;

        boolean clickedLockedSlot = event.getClickedInventory() instanceof PlayerInventory && event.getSlot() == locked;
        boolean hotkeyedLockedSlot = event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() == locked;
        if (!clickedLockedSlot && !hotkeyedLockedSlot) return;

        event.setCancelled(true);
        locks.denied(player);
    }

    /** True (after telling the player) if the item in their selected hotbar slot is locked. */
    private boolean deny(Player player) {
        if (!locks.holdingLocked(player)) return false;
        locks.denied(player);
        return true;
    }

    // ------------------------------------------------------------------ Clean-up

    /** A lock does not survive death or leaving. */
    @Override
    protected void onPlayerDeath(Player player) {
        locks.clear(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        locks.clear(player);
    }
}
