package net.rose.customplugin.weapon.killtoken;

import net.rose.customplugin.util.Armor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.function.IntSupplier;

public final class KillTokenListener implements Listener {

    private final KillToken killToken;
    private final IntSupplier tokensPerKill;

    /** @param tokensPerKill current drop amount (higher during Kill Token Rain) */
    public KillTokenListener(KillToken killToken, IntSupplier tokensPerKill) {
        this.killToken = killToken;
        this.tokensPerKill = tokensPerKill;
    }

    public KillTokenListener(KillToken killToken) {
        this(killToken, () -> 1);
    }

    /** Drops tokens at the death spot. Victims with no armor drop nothing. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        if (Armor.isNaked(victim)) return; // inventory is still intact here

        int amount = Math.max(1, tokensPerKill.getAsInt());
        victim.getWorld().dropItemNaturally(victim.getLocation(), killToken.create(amount));
    }
}
