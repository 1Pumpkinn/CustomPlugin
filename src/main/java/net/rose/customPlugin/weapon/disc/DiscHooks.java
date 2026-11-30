package net.rose.customPlugin.weapon.disc;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** What a weapon built on {@link ZeusDiscFlight} wants to happen when its disc hits something and when it comes home. */
public interface DiscHooks {

    /** The disc hit this target (on the way out or the way back). Not called when a shield stopped it. */
    void onHit(Player owner, LivingEntity target);

    /** The flight is over (the disc is home, or ended for any other reason). */
    void onEnd(Player owner);
}
