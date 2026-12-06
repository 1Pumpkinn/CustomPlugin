package net.rose.customPlugin.weapon.gravestonemace;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class GravestoneMace extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x8E99A8);

    private final JavaPlugin plugin;
    private Gravestones gravestones;
    private LeapSlam slam;
    private RootEffect roots;

    public GravestoneMace(JavaPlugin plugin) {
        super(plugin, "gravestonemace", "gravestone_mace", "Gravestone Mace", COLOR, Material.MACE);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.passive("Hitting something with the mace gives it Slowness for "
                        + GravestoneMaceListener.SLOW_TICKS / 20 + "s"),
                Ability.offhand("Throw a gravestone: once it hits the ground it deals " + (int) (Gravestones.DAMAGE / 2)
                        + " hearts and knocks enemies back, stays there for " + Gravestones.STAND_TICKS / 20
                        + "s and blocks movement (" + GravestoneMaceListener.GRAVESTONE_COOLDOWN_MS / 1000
                        + "s cooldown)"),
                Ability.of("Sneak + Offhand", "Leap into the air and slam down, rooting the players you hit for "
                        + LeapSlam.ROOT_TICKS / 20 + "s (" + GravestoneMaceListener.SLAM_COOLDOWN_MS / 1000
                        + "s cooldown)"));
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
        this.roots = new RootEffect(plugin);
        this.gravestones = new Gravestones(plugin, context.deaths(), key().getKey());
        this.slam = new LeapSlam(plugin, context.deaths(), roots, key().getKey());
        return new GravestoneMaceListener(context, this, gravestones, slam, roots);
    }

    @Override
    public void onDisable() {
        if (gravestones != null) gravestones.removeAll();
        if (slam != null) slam.cancelAll();
        if (roots != null) roots.shutdown();
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("fire_aspect");
    }

    @Override
    protected Map<String, Integer> enchantLevels() {
        return Map.of("wind_burst", 1);
    }

    @Override
    public int defaultTier() {
        return 1;
    }

    @Override
    public int defaultPrice() {
        return 128;
    }
}
