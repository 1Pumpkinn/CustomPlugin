package net.rose.customPlugin.weapon.gridbreaker;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent;

public final class GridbreakerListener extends AbilityListener<Gridbreaker> {

    private static final long DIVE_COOLDOWN_MS = 20_000;
    private static final long WAVE_COOLDOWN_MS = 40_000;
    private static final String DIVE_ID = "gridbreaker_dive";
    private static final String WAVE_ID = "gridbreaker_wave";

    private final GridEffects effects;

    public GridbreakerListener(WeaponContext context, Gridbreaker weapon, GridEffects effects) {
        super(context, weapon);
        this.effects = effects;
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (sneaking) {
            if (onCooldown(player, WAVE_ID)) return;
            startCooldown(player, WAVE_ID, "Shockwave", WAVE_COOLDOWN_MS);
            effects.slam(player);
        } else {
            if (onCooldown(player, DIVE_ID)) return;
            startCooldown(player, DIVE_ID, "Skyfall", DIVE_COOLDOWN_MS);
            effects.dive(player);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL
                && event.getEntity() instanceof Player player && effects.isDiving(player)) {
            event.setCancelled(true);
        }
    }
}
