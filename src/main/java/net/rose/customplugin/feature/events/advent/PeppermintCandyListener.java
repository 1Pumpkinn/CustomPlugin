package net.rose.customplugin.feature.events.advent;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class PeppermintCandyListener implements Listener {

    private final PeppermintCandy candy;

    public PeppermintCandyListener(PeppermintCandy candy) {
        this.candy = candy;
    }

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        if (!candy.isCandy(event.getItem())) return;

        Player player = event.getPlayer();
        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PeppermintCandy.RESISTANCE_TICKS,
                PeppermintCandy.RESISTANCE_AMPLIFIER, false, true, true));
    }
}
