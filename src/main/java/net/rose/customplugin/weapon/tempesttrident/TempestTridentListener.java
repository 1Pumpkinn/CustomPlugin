package net.rose.customplugin.weapon.tempesttrident;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.PrimedAbility;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.api.target.Targets;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TempestTridentListener extends AbilityListener<TempestTrident> {

    private static final long THROW_COOLDOWN_MS = 30_000;
    /** Forget tridents that never hit after this. */
    private static final long EMPOWERED_TIMEOUT_MS = 5 * 60_000L;

    private record Empowered(UUID thrower, long at) {
    }

    private final TempestSpinEffect spin;
    /** Trident whose impact deals no damage. */
    private final NamespacedKey spinHitKey = key("tempest_spin_hit");

    private final PrimedAbility throwing;
    /** Trident ID -> thrower. */
    private final Map<UUID, Empowered> empowered = new HashMap<>();

    public TempestTridentListener(WeaponContext context, TempestTrident trident, TempestSpinEffect spin) {
        super(context, trident);
        this.spin = spin;
        this.throwing = primedAbility("tempest_throw", "Tempest", THROW_COOLDOWN_MS);
    }

    /** F primes the next throw. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (throwing.prime(player)) player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 0.6f, 1.6f);
    }

    /** The next throw gets the ability. */
    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        if (!(thrown.getShooter() instanceof Player player)) return;
        if (!weapon.isWeapon(thrown.getItemStack())) return;
        if (!throwing.spend(player)) return;

        long now = System.currentTimeMillis();
        empowered.values().removeIf(entry -> now - entry.at() > EMPOWERED_TIMEOUT_MS);
        empowered.put(thrown.getUniqueId(), new Empowered(player.getUniqueId(), now));
    }

    /** A hit starts the spin and returns the trident. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Trident thrown)) return;
        Empowered entry = empowered.remove(thrown.getUniqueId());
        if (entry == null) return;

        Player thrower = plugin.getServer().getPlayer(entry.thrower());
        Entity hit = event.getHitEntity();
        if (thrower == null || !(hit instanceof LivingEntity victim) || !Targets.canTarget(thrower, victim)) return;

        // before impact damage is removed
        thrown.getPersistentDataContainer().set(spinHitKey, PersistentDataType.BYTE, (byte) 1);
        thrown.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        ItemStack returned = thrown.getItemStack().clone();
        Location hitAt = thrown.getLocation();

        // wait for vanilla hit handling
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (thrown.isValid()) thrown.remove();
            if (!thrower.isOnline()) {
                // thrower left: keep the trident
                if (thrower.getGameMode() != GameMode.CREATIVE) hitAt.getWorld().dropItemNaturally(hitAt, returned);
                return;
            }

            spin.start(thrower, victim);
            if (thrower.getGameMode() == GameMode.CREATIVE) return; // creative throws don't use the item
            for (ItemStack leftover : thrower.getInventory().addItem(returned).values()) {
                thrower.getWorld().dropItemNaturally(thrower.getLocation(), leftover);
            }
        });
    }

    /** The spin is the only damage. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onImpactDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Trident thrown)) return;
        if (thrown.getPersistentDataContainer().has(spinHitKey, PersistentDataType.BYTE)) event.setDamage(0);
    }
}
