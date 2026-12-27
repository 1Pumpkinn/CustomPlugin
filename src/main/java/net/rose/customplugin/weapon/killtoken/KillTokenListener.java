package net.rose.customPlugin.weapon.killtoken;

import net.rose.customPlugin.util.Armor;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.function.IntSupplier;

public final class KillTokenListener implements Listener {

    private final KillToken killToken;
    private final IntSupplier tokensPerKill;

    /**
     * @param tokensPerKill how many tokens a kill drops right now (1 normally, more while the Kill Token Rain runs)
     */
    public KillTokenListener(KillToken killToken, IntSupplier tokensPerKill) {
        this.killToken = killToken;
        this.tokensPerKill = tokensPerKill;
    }

    public KillTokenListener(KillToken killToken) {
        this(killToken, () -> 1);
    }

    /**
     * Drops kill tokens on the ground where the victim died.
     * They are not placed in anyone's inventory; players pick them up like any other item.
     * A victim wearing no armor at all (naked) drops nothing.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        if (Armor.isNaked(victim)) return; // the inventory is still intact while the death event runs

        int amount = Math.max(1, tokensPerKill.getAsInt());
        victim.getWorld().dropItemNaturally(victim.getLocation(), killToken.create(amount));
    }

    /**
     * For testing: a mannequin killed by a player drops kill tokens like a player would, by the same rules (the
     * rain's amount, nothing if it wears no armor).
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMannequinDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Mannequin mannequin)) return;
        if (mannequin.getKiller() == null) return;
        if (Armor.isNaked(mannequin)) return;

        int amount = Math.max(1, tokensPerKill.getAsInt());
        mannequin.getWorld().dropItemNaturally(mannequin.getLocation(), killToken.create(amount));
    }
}
