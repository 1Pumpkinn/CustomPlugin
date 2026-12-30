package net.rose.customplugin.weapon.firewhip;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.entity.Player;

public final class FireWhipListener extends AbilityListener<FireWhip> {

    private static final String LASH_ID = "fire_whip";
    private static final long LASH_COOLDOWN_MS = 25_000;

    private final WhipLash lash;

    public FireWhipListener(WeaponContext context, FireWhip whip, WhipLash lash) {
        super(context, whip);
        this.lash = lash;
    }

    /** F cracks the whip. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (onCooldown(player, LASH_ID)) return; // boss bar shows time left

        lash.crack(player);
        startCooldown(player, LASH_ID, "Fire Whip", LASH_COOLDOWN_MS);
    }
}
