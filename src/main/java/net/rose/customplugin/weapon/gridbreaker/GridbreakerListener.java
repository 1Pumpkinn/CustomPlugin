package net.rose.customplugin.weapon.gridbreaker;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;

public final class GridbreakerListener extends AbilityListener<Gridbreaker> {

    private static final long DASH_COOLDOWN_MS = 20_000;
    private static final String DASH_ID = "gridbreaker_dash";

    private final GridEffects effects;

    public GridbreakerListener(WeaponContext context, Gridbreaker weapon, GridEffects effects) {
        super(context, weapon);
        this.effects = effects;
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (player.isInsideVehicle() || player.isGliding()) return;
        if (effects.isDashing(player)) return; // still in the air: no second dash, no wasted cooldown
        if (onCooldown(player, DASH_ID)) return;
        startCooldown(player, DASH_ID, "Overdrive", DASH_COOLDOWN_MS);
        effects.dash(player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL
                && event.getEntity() instanceof Player player && effects.isFallSafe(player)) {
            event.setCancelled(true);
        }
    }

    /** Landing from the dash must not trample crops or crush turtle eggs. */
    @EventHandler
    public void onTrample(PlayerInteractEvent event) {
        if (event.getAction() != Action.PHYSICAL || !effects.isFallSafe(event.getPlayer())) return;
        Block block = event.getClickedBlock();
        if (block != null && (block.getType() == Material.FARMLAND || block.getType() == Material.TURTLE_EGG)) {
            event.setCancelled(true);
        }
    }
}
