package net.rose.customplugin.feature.killeffect;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * An effect that plays where a player dies when another player killed them. A player can use it when they have the
 * permission {@link #permission()} (customplugin.killeffect.&lt;id&gt; by default), so ranks can be given effects with
 * a permissions plugin.
 */
public interface KillEffect {

    /** Lower case, no spaces: the /killeffect name and the end of the permission. */
    String id();

    String displayName();

    default String permission() {
        return "customplugin.killeffect." + id();
    }

    /** Plays the effect at {@code at} (where the victim died). Called on the main thread. */
    void play(Location at, Player killer, LivingEntity victim);

    /** Removes anything the effect still has in the world; called when the plugin disables. */
    default void shutdown() {
    }
}
