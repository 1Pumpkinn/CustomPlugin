package net.rose.customPlugin.weapon.plaguescythe;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.AbilityListener;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Plague Scythe: the offhand key (F) tethers the nearest player to you, see {@link PlagueTether}. */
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
        if (!ready(player, TETHER_ID)) return; // the boss bar already shows the time left
        if (!tether.start(player)) {
            // Nobody to tether, so the cooldown is not spent.
            player.sendActionBar(Component.text("No player nearby", NamedTextColor.GRAY));
            return;
        }
        startCooldown(player, TETHER_ID, "Plague Tether", BossBar.Color.GREEN, COOLDOWN_MS);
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
