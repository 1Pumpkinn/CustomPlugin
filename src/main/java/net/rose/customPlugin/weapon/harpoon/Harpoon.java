package net.rose.customPlugin.weapon.harpoon;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.weapon.metalicmace.ChainEffects;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class Harpoon extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x4F9DA6);

    private final JavaPlugin plugin;
    private ChainEffects chains;
    private NetEffect nets;
    private HarpoonVisual visual;
    private HarpoonListener listener;

    public Harpoon(JavaPlugin plugin) {
        super(plugin, "harpoon", "harpoon", "Harpoon", COLOR, Material.TRIDENT);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Throw", "The harpoon hooks the first target it hits and drags them to you on a lead (20s cooldown)"),
                Ability.offhand("Shoot a net that lands on the ground and slows everyone standing in it for 5s (25s cooldown)"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.chains = new ChainEffects(plugin);
        this.nets = new NetEffect(plugin);
        this.visual = new HarpoonVisual(plugin);
        this.listener = new HarpoonListener(context, this, chains, nets, visual);
        return listener;
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.shutdown();
        if (nets != null) nets.removeAll();
        if (visual != null) visual.removeAll();
        if (chains != null) chains.shutdown();
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 24;
    }
}
