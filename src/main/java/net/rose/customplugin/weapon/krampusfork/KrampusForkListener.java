package net.rose.customplugin.weapon.krampusfork;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * <ul>
 *   <li>F: primes the next hit to lock a random hotbar item for {@link KrampusFork#LOCK_SECONDS} seconds.</li>
 *   <li>Passive: fully charged hits deal {@link KrampusFork#EXTRA_ARMOR_WEAR} extra armor durability damage.</li>
 * </ul>
 */
public final class KrampusForkListener extends AbilityListener<KrampusFork> {

    private static final long LOCK_COOLDOWN_MS = 25_000;

    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Attack cooldown above this counts as fully charged. */
    private static final float FULL_CHARGE = 0.9f;

    private final HotbarLocks locks;
    private final KrampusForkVisual visual;
    /** Charge of each player's latest swing. */
    private final Map<UUID, Float> swingCharge = new HashMap<>();
    private final PrimedAbility lock;

    public KrampusForkListener(WeaponContext context, KrampusFork fork, HotbarLocks locks, KrampusForkVisual visual) {
        super(context, fork);
        this.locks = locks;
        this.visual = visual;
        this.lock = primedAbility("krampus_lock", "Krampus Lock", LOCK_COOLDOWN_MS);
    }

    /** F primes the next hit. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (lock.prime(player)) player.playSound(player.getLocation(), Sound.BLOCK_CHAIN_PLACE, 0.8f, 0.7f);
    }

    /** Read here because the damage event runs after the charge resets. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPreAttack(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        swingCharge.put(player.getUniqueId(), player.getAttackCooldown());
    }

    /** Only landed hits count. */
    @Override
    protected void onMeleeHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event) {
        // passive armor wear
        Float charge = swingCharge.remove(attacker.getUniqueId());
        if (charge != null && charge >= FULL_CHARGE && !victim.isDead()) drainArmor(victim);

        // primed lock
        if (victim instanceof Player target && lock.isPrimed(attacker)) {
            int slot = randomHotbarSlot(target);
            if (slot < 0) return; // empty hotbar: keep the prime
            lock.spend(attacker);
            locks.lock(target, slot, KrampusFork.LOCK_SECONDS);
            target.getWorld().playSound(target.getLocation(), Sound.ENTITY_IRON_GOLEM_REPAIR, 0.8f, 0.6f);
        } else if (victim instanceof Mannequin dummy && lock.isPrimed(attacker)) {
            // mannequins lock the held item
            if (!locks.lockMannequin(dummy, KrampusFork.LOCK_SECONDS)) return;
            lock.spend(attacker);
            dummy.getWorld().playSound(dummy.getLocation(), Sound.ENTITY_IRON_GOLEM_REPAIR, 0.8f, 0.6f);
        }
    }

    /** Random non-empty hotbar slot, or -1. */
    private static int randomHotbarSlot(Player player) {
        List<Integer> filled = new ArrayList<>();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item != null && !item.getType().isAir()) filled.add(slot);
        }
        if (filled.isEmpty()) return -1;
        return filled.get(ThreadLocalRandom.current().nextInt(filled.size()));
    }

    /** Damages each worn piece, skipping unbreakables. */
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

    // LOWEST so other weapons see the event as cancelled.

    /** Blocks using the locked item (blocks still work). */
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

    /** No attacking with it. */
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

    /** Projectiles and potions. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onLaunch(PlayerLaunchProjectileEvent event) {
        Player player = event.getPlayer();
        if (player.getInventory().getItemInMainHand().isSimilar(event.getItemStack()) && deny(player)) {
            event.setCancelled(true);
        }
    }

    /** Tridents. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTridentThrow(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        if (!(thrown.getShooter() instanceof Player player)) return;
        if (player.getInventory().getItemInMainHand().isSimilar(thrown.getItemStack()) && deny(player)) {
            event.setCancelled(true);
        }
    }

    /** Every thrown fork uses the fork model. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThrown(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        if (!(thrown.getShooter() instanceof Player)) return;
        if (!weapon.isWeapon(thrown.getItemStack())) return;
        visual.attach(thrown);
    }

    /** Restores models on chunk load, delayed a tick since entities can't spawn during loading. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (!(entity instanceof Trident trident) || !weapon.isWeapon(trident.getItemStack())) continue;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (trident.isValid() && !visual.isAttached(trident)) visual.attach(trident);
            });
        }
    }

    /** No swapping it to the offhand. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (deny(event.getPlayer())) event.setCancelled(true);
    }

    /** No dropping it to reset the lock. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDropLocked(PlayerDropItemEvent event) {
        if (deny(event.getPlayer())) event.setCancelled(true);
    }

    /** No moving it in inventories. */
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

    /** True (and re-shows the lock) if the held slot is locked. */
    private boolean deny(Player player) {
        if (!locks.holdingLocked(player)) return false;
        locks.denied(player);
        return true;
    }

    /** Locks clear on death or quit. */
    @Override
    protected void onPlayerDeath(Player player) {
        locks.clear(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        locks.clear(player);
        swingCharge.remove(player.getUniqueId());
    }
}
