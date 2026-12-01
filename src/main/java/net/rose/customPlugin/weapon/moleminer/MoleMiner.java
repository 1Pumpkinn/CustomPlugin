package net.rose.customPlugin.weapon.moleminer;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Moler Miner: a pickaxe that digs two blocks at a time (/toggle mole) and can trap a player under a cobweb. */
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
        return listener;
    }

    /** Flips the player's 1x2 mining on or off. Returns the new state. */
    public boolean toggleMole(Player player) {
        return listener != null && listener.toggle(player);
    }

    @Override
    public void onDisable() {
        if (listener != null) listener.shutdown();
    }

    @Override
    public int defaultTier() {
        return 2;
    }

    @Override
    public int defaultPrice() {
        return 32;
    }
}
