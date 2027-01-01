package net.rose.customplugin.weapon.gravestonemace;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class GravestoneMace extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x8E99A8);

    private final JavaPlugin plugin;

    public GravestoneMace(JavaPlugin plugin) {
        super(plugin, "gravestonemace", "gravestone_mace", "Gravestone Mace", COLOR, Material.MACE);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.passive("Hitting something with the mace gives it Slowness for "
                        + GravestoneMaceListener.SLOW_TICKS / 20 + "s"),
                Ability.offhand("Throw a gravestone: once it hits the ground it knocks enemies back and gives them "
                        + "Weakness and Wither for " + Gravestones.EFFECT_TICKS / 20
                        + "s, stays there for " + Gravestones.STAND_TICKS / 20
                        + "s and blocks movement"),
                Ability.of("Shift + Offhand", "Leap into the air and slam down, rooting the players you hit for "
                        + LeapSlam.ROOT_TICKS / 20 + "s. Needs " + GravestoneMaceListener.SLAM_HEADROOM
                        + " blocks of room above you"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was buried under <killer>'s <weapon>",
                "<killer> laid <victim> to rest with the <weapon>",
                "<victim> earned a headstone from <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        RootEffect roots = new RootEffect(plugin);
        Gravestones gravestones = new Gravestones(plugin, context.deaths(), key().getKey());
        LeapSlam slam = new LeapSlam(plugin, context.deaths(), roots, key().getKey());
        context.onDisable(gravestones::removeAll);
        context.onDisable(slam::cancelAll);
        context.onDisable(roots::shutdown);
        return new GravestoneMaceListener(context, this, gravestones, slam, roots);
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("fire_aspect");
    }

    @Override
    protected Map<String, Integer> enchantLevels() {
        return Map.of("wind_burst", 1);
    }
}
