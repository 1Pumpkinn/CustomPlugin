package net.rose.customplugin.api.motion;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/** Open space a movement ability needs above the caster, so it can't be used in tunnels. */
public final class Headroom {

    private static final double STANDING_HEIGHT = 1.8;
    private static final double HALF_WIDTH = 0.29; // just inside the hitbox, so touching walls don't count

    private Headroom() {
    }

    /** Whether there are {@code blocks} of open space above a standing player's head. */
    public static boolean has(Player player, int blocks) {
        double x = player.getLocation().getX();
        double head = player.getLocation().getY() + STANDING_HEIGHT; // not the hitbox, which shrinks on sneak
        double z = player.getLocation().getZ();
        return !player.wouldCollideUsing(new BoundingBox(
                x - HALF_WIDTH, head, z - HALF_WIDTH,
                x + HALF_WIDTH, head + blocks, z + HALF_WIDTH));
    }

    /** {@link #has}, telling the player why if not. */
    public static boolean require(Player player, int blocks) {
        if (has(player, blocks)) return true;
        player.sendActionBar(Component.text("Not enough room: you need " + blocks + " blocks above you",
                NamedTextColor.RED));
        return false;
    }
}
