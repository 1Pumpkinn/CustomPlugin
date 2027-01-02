package net.rose.customplugin.weapon.killtoken;

import net.rose.customplugin.util.Armor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.function.IntSupplier;
import java.util.function.ToIntFunction;

public final class KillTokenListener implements Listener {

    private final KillToken killToken;
    private final IntSupplier tokensPerKill;

    private final ToIntFunction<Player> bonus;

    /**
     * @param tokensPerKill current drop amount (higher during Kill Token Rain)
     * @param bonus         extra tokens the killer earns, e.g. from an enchant
     */
    public KillTokenListener(KillToken killToken, IntSupplier tokensPerKill, ToIntFunction<Player> bonus) {
        this.bonus = bonus;
        this.killToken = killToken;
        this.tokensPerKill = tokensPerKill;
    }

    /** Drops tokens at the death spot. Victims with no armor drop nothing. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        if (Armor.isNaked(victim)) return; // inventory is still intact here

        int amount = Math.max(1, tokensPerKill.getAsInt()) + bonus.applyAsInt(killer);
        victim.getWorld().dropItemNaturally(victim.getLocation(), killToken.create(amount));
    }
}
