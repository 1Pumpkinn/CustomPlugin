package net.rose.customPlugin.weapon.gridbreaker;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.entity.Player;

public final class GridbreakerListener extends AbilityListener<Gridbreaker> {

    private static final long ZAP_COOLDOWN_MS = 20_000;
    private static final long WAVE_COOLDOWN_MS = 40_000;
    private static final String ZAP_ID = "gridbreaker_zap";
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
            if (onCooldown(player, ZAP_ID)) return;
            startCooldown(player, ZAP_ID, "Zap", ZAP_COOLDOWN_MS);
            effects.zap(player);
        }
    }
}
