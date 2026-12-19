package net.rose.customPlugin.weapon.bloodthirstscythe;

import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class BloodthirstScythe extends CustomWeapon {

    public static final TextColor BLOOD = TextColor.color(0xC4121F);

    public BloodthirstScythe(JavaPlugin plugin) {
        super(plugin, "bloodthirstscythe", "bloodthirst_scythe", "Bloodthirst Scythe", BLOOD, Material.NETHERITE_SWORD);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.of("Hit", "Store 0.3 hearts per hit (max 4)"),
                Ability.offhand("Vampire sweep slash in front of you for 2.5 hearts of true damage and steal it back for health"),
                Ability.of("Crouch + Offhand", "Spend every stored heart to heal yourself. Cooldown is 1s per 0.1 hearts healed (4 hearts = 40s); no blood is stored while it recharges"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was drained dry by <killer>'s <weapon>",
                "<killer> swept <victim> away with the <weapon>",
                "<victim> fed <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        return new BloodthirstScytheListener(context, this, new VampireSweepEffect(context.deaths(), key().getKey()));
    }

    @Override
    public int defaultTier() {
        return 1;
    }

    @Override
    public int defaultPrice() {
        return 72;
    }
}
