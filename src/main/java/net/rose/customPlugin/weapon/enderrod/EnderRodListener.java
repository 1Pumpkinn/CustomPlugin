package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.RightClick;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.spawn.AbilityZone;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.GameMode;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class EnderRodListener extends AbilityListener<EnderRod> {

    private static final String CAST_ID = "ender_rod";
    private static final long CAST_COOLDOWN_MS = 8_000;

    private final EnderBobbers bobbers;

    public EnderRodListener(WeaponContext context, EnderRod rod, EnderBobbers bobbers) {
        super(context, rod);
        this.bobbers = bobbers;
    }

    /** The rod is a right-click weapon, so F is left alone. */
    @Override
    protected boolean usesOffhand() {
        return false;
    }

    // Not ignoreCancelled, see RightClick. Cancelling the click also stops the vanilla cast, so no real hook is made.
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (!RightClick.isUse(event) || event.getHand() != EquipmentSlot.HAND) return;
        if (!weapon.isWeapon(event.getItem())) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        if (AbilityZone.contains(player)) return; // abilities are off in the spawn zone
        if (RightClick.yieldsToBlock(event)) return;

        event.setCancelled(true); // no vanilla fishing hook
        if (!ready(player, CAST_ID)) return; // the boss bar already shows the time left

        bobbers.cast(player);
        startCooldown(player, CAST_ID, "Ender Rod", BossBar.Color.PURPLE, CAST_COOLDOWN_MS);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        if (!bobbers.isBobber(projectile) || !(projectile.getShooter() instanceof Player player)) return;

        if (event.getHitEntity() instanceof LivingEntity victim) {
            bobbers.swap(player, victim);
        } else if (event.getHitBlock() != null) {
            bobbers.teleportTo(player, event.getHitBlock(), event.getHitBlockFace());
        }
        projectile.remove();
    }
}
