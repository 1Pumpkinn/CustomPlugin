package net.rose.customPlugin.contracts;

import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.ShopCategory;
import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.shop.WeaponPurchaseEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Counts what players do towards their daily contracts (see {@link ContractManager}). Everything is counted at
 * MONITOR priority and only for things that really happened (not cancelled). Steps and the turtle armor are not
 * events: the manager checks them on a timer.
 */
public final class ContractListener implements Listener {

    private final JavaPlugin plugin;
    private final ContractManager contracts;
    private final WeaponManager weapons;

    public ContractListener(JavaPlugin plugin, ContractManager contracts, WeaponManager weapons) {
        this.plugin = plugin;
        this.contracts = contracts;
        this.weapons = weapons;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        contracts.daily(event.getPlayer()); // loads today's contracts, dealing them if it is a new day
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        contracts.onQuit(event.getPlayer());
    }

    // ------------------------------------------------------------------ Kills

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null && !killer.equals(victim) && killer.isOnline()) contracts.recordKill(killer);
        contracts.recordDeath(victim); // after the kill, so killing someone while dying still counts for the killer only
    }

    // ------------------------------------------------------------------ Damage

    /** Damage dealt: only hits that land on another player count, by hand or with arrows, tridents and abilities. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageDealt(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim) || !victim.isOnline()) return;
        Player attacker = playerBehind(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;

        contracts.add(attacker, ContractType.DEAL_DAMAGE, dealt(event, victim));
    }

    /** Damage taken, from anything. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageTaken(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim) || !victim.isOnline()) return;
        GameMode mode = victim.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) return;

        contracts.add(victim, ContractType.TAKE_DAMAGE, dealt(event, victim));
    }

    /** What the hit really takes: never more than the victim had left, and nothing for a hit that was fully blocked. */
    private static double dealt(EntityDamageEvent event, LivingEntity victim) {
        double amount = Math.min(event.getFinalDamage(), victim.getHealth() + victim.getAbsorptionAmount());
        return Math.max(0, amount);
    }

    private static Player playerBehind(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) return shooter;
        return null;
    }

    // ------------------------------------------------------------------ Totems, blocks, fishing, shots

    /** A player's totem popped (the event is not cancelled, so it really saved them). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent event) {
        if (event.getEntity() instanceof Player player && player.isOnline()) {
            contracts.add(player, ContractType.POP_TOTEMS, 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;
        contracts.add(player, ContractType.BREAK_BLOCKS, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            contracts.add(event.getPlayer(), ContractType.FISH, 1);
        }
    }

    /** Arrows shot from a bow (crossbows don't count). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getBow() == null || event.getBow().getType() != Material.BOW) return;
        contracts.add(player, ContractType.BOW_SHOTS, 1);
    }

    // ------------------------------------------------------------------ Shields

    /**
     * A shield is broken when an axe hits a player who is blocking and the shield goes on cooldown. The cooldown is
     * looked at a tick later, once vanilla has had its say, and only a shield that was ready before the hit counts.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShieldHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof Player victim) || attacker.equals(victim)) return;
        if (!attacker.getInventory().getItemInMainHand().getType().name().endsWith("_AXE")) return;
        if (!victim.isBlocking() || victim.hasCooldown(Material.SHIELD)) return;

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (attacker.isOnline() && victim.hasCooldown(Material.SHIELD)) {
                contracts.add(attacker, ContractType.BREAK_SHIELDS, 1);
            }
        });
    }

    // ------------------------------------------------------------------ Shop

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPurchase(WeaponPurchaseEvent event) {
        CustomWeapon weapon = weapons.byId(event.weaponId());
        if (weapon == null || weapon.shopCategory() != ShopCategory.WEAPON) return; // armor is not a weapon

        ContractType type = switch (event.tier()) {
            case 1 -> ContractType.BUY_TIER_1;
            case 2 -> ContractType.BUY_TIER_2;
            case 3 -> ContractType.BUY_TIER_3;
            default -> null;
        };
        if (type != null) contracts.add(event.player(), type, 1);
    }
}
