package net.rose.customPlugin.weapon.firewhip;

import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.entity.Player;

public final class FireWhipListener extends AbilityListener<FireWhip> {

    private static final String LASH_ID = "fire_whip";
    private static final long LASH_COOLDOWN_MS = 25_000;

    private final WhipLash lash;

    public FireWhipListener(WeaponContext context, FireWhip whip, WhipLash lash) {
        super(context, whip);
        this.lash = lash;
    }

    /** Offhand key (F) while holding the whip cracks it. The swap itself is cancelled by AbilityListener. */
    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (!ready(player, LASH_ID)) return; // the boss bar already shows the time left

        lash.crack(player);
        startCooldown(player, LASH_ID, "Fire Whip", BossBar.Color.RED, LASH_COOLDOWN_MS);
    }
}
