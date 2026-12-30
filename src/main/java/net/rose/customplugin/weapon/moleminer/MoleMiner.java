package net.rose.customplugin.weapon.moleminer;

import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Pickaxe with 1x2 mining (/toggle mole) and a cobweb trap. */
public final class MoleMiner extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x8B6B4A);

    private MoleMinerListener listener;

    public MoleMiner(JavaPlugin plugin) {
        super(plugin, "molerminer", "mole_miner", "Moler Miner", COLOR, Material.NETHERITE_PICKAXE);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.passive("Run /toggle mole to mine a 2 block line every time to break a block"),
                Ability.offhand("Aim at a player to head cob them and a pressure plate below them"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of();
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new MoleMinerListener(context, this);
        context.onDisable(listener::shutdown);
        return listener;
    }

    /** Toggles 1x2 mining; returns the new state. */
    public boolean toggleMole(Player player) {
        return listener != null && listener.toggle(player);
    }
}
