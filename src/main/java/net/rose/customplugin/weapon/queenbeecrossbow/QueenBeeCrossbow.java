package net.rose.customplugin.weapon.queenbeecrossbow;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class QueenBeeCrossbow extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xF2B705);

    private final JavaPlugin plugin;

    public QueenBeeCrossbow(JavaPlugin plugin) {
        super(plugin, "queenbeecrossbow", "queen_bee_crossbow", "Queen Bee Crossbow", COLOR, Material.CROSSBOW);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Shoot 5 homing stingers that deal half a heart each"),
                Ability.passive("Arrows have a 5% chance to inflict Poison I for 5 seconds"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was swarmed by <killer>'s <weapon>",
                "<victim> got stung to death by <killer>'s <weapon>",
                "<killer>'s <weapon> sent a swarm after <victim>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        StingerSwarm swarm = new StingerSwarm(plugin, context.deaths(), key().getKey());
        context.onDisable(swarm::removeAll);
        return new QueenBeeCrossbowListener(context, this, swarm);
    }

    /** Ends every stinger in the air. */
}
