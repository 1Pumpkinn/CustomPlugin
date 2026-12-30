package net.rose.customplugin.weapon.plaguescythe;

import net.rose.customplugin.api.AbilityListener;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** F tethers a player or mob, see {@link PlagueTether}. */
public final class PlagueScytheListener extends AbilityListener<PlagueScythe> {

    public static final long COOLDOWN_MS = 40_000;
    private static final String TETHER_ID = "plague_tether";

    private final PlagueTether tether;

    public PlagueScytheListener(WeaponContext context, PlagueScythe weapon, PlagueTether tether) {
        super(context, weapon);
        this.tether = tether;
    }

    @Override
    protected void onOffhand(Player player, boolean sneaking) {
        if (onCooldown(player, TETHER_ID)) return; // boss bar shows time left
        if (!tether.start(player)) {
            return;
        }
        startCooldown(player, TETHER_ID, "Plague Tether", COOLDOWN_MS);
        player.playSound(player.getLocation(), Sound.ENTITY_EVOKER_CAST_SPELL, 1f, 0.7f);
    }

    @Override
    protected void onPlayerDeath(Player player) {
        tether.endFor(player);
    }

    @Override
    protected void onPlayerQuit(Player player) {
        tether.endFor(player);
    }
}
