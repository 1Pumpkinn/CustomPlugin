package net.rose.customplugin.weapon.harpoon;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.rose.customplugin.weapon.metalicmace.ChainEffects;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class Harpoon extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x4F9DA6);

    private final JavaPlugin plugin;

    public Harpoon(JavaPlugin plugin) {
        super(plugin, "harpoon", "harpoon", "Harpoon", COLOR, Material.TRIDENT);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Throw", "The harpoon hooks an entity and drags them to you"),
                Ability.offhand("Shoot a net that lands on the ground and lasts 5s, slowing everyone in it and stopping them jumping"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        ChainEffects chains = new ChainEffects(plugin);
        NetEffect nets = new NetEffect(plugin);
        HarpoonVisual visual = new HarpoonVisual(plugin);
        HarpoonListener listener = new HarpoonListener(context, this, chains, nets, visual);
        context.onDisable(listener::shutdown);
        context.onDisable(nets::removeAll);
        context.onDisable(visual::removeAll);
        context.onDisable(chains::shutdown);
        return listener;
    }
}
