package net.rose.customplugin.weapon.disc;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** Callbacks for weapons using {@link ZeusDiscFlight}. */
public interface DiscHooks {

    /** The disc hit a target. Not called if shielded. */
    void onHit(Player owner, LivingEntity target);

    /** The flight ended. */
    void onEnd(Player owner);
}
