package net.rose.customPlugin.weapon.gingerbreadshield;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class GingerbreadShield extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0xC8793A);

    private GingerbreadShieldListener listener;

    public GingerbreadShield(JavaPlugin plugin) {
        super(plugin, "gingerbreadshield", "gingerbread_shield", "Gingerbread Shield", COLOR, Material.SHIELD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Place a gingerbread wall in front of you, 5 wide and 3 tall, that lasts 6s "
                        + "(double tap F to move the shield between your main hand and offhand)"),
                Ability.passive("Whenever your shield is disabled, crumbs spill on the ground: enemies walking on them "
                        + "are slowed and can't sprint. Your shield stays disabled 20% longer"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.listener = new GingerbreadShieldListener(context, this);
        return listener;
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
