package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.spawn.AbilityZone;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerFishEvent;

public final class EnderRodListener extends AbilityListener<EnderRod> {

    private static final String CAST_ID = "ender_rod";
    private static final long CAST_COOLDOWN_MS = 8_000;

    private final EnderHooks hooks;

    public EnderRodListener(WeaponContext context, EnderRod rod, EnderHooks hooks) {
        super(context, rod);
        this.hooks = hooks;
    }

    /**
     * Offhand key (F) casts the ability hook; pressing it again while any hook is out pulls it back in. Right-click is
     * left to vanilla: it casts a normal fishing line.
     */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        FishHook out = hooks.activeHook(player);
        if (out != null) {
            hooks.reel(player, out);
            consumedOffhand(player);
            return;
        }
        if (!ready(player, CAST_ID)) return; // the boss bar already shows the time left

        hooks.cast(player);
        startCooldown(player, CAST_ID, "Ender Rod", BossBar.Color.PURPLE, CAST_COOLDOWN_MS);
    }

    /** Our hook never catches anything. */
    @EventHandler
    public void onFish(PlayerFishEvent event) {
        if (hooks.isHook(event.getHook())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(ProjectileHitEvent event) {
        Projectile projectile = event.getEntity();
        if (!hooks.isHook(projectile) || !(projectile.getShooter() instanceof Player player)) return;

        // Only a player or mob does anything; the ground or a wall just ends the cast.
        if (event.getHitEntity() instanceof LivingEntity victim && !AbilityZone.contains(player)) {
            hooks.swap(player, victim);
        }
        projectile.remove();
    }
}
