package net.rose.customplugin.weapon.shadowdagger;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.Ability;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class ShadowDagger extends CustomWeapon {

    public static final TextColor SHADOW = TextColor.color(0x7A4FB5);

    private final JavaPlugin plugin;

    public ShadowDagger(JavaPlugin plugin) {
        super(plugin, "shadowdagger", "shadow_dagger", "Shadow Dagger", SHADOW, Material.NETHERITE_SWORD);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Throw your dagger, doing 1 heart of damage and giving blindness to whoever you hit for 2 seconds"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was stabbed in the dark by <killer>'s <weapon>",
                "<victim> never saw <killer>'s <weapon> coming",
                "<killer> buried a <weapon> in <victim>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        ShadowDaggerEffect effect = new ShadowDaggerEffect(plugin, context.deaths(), key().getKey());
        context.onDisable(effect::removeAll);
        return new ShadowDaggerListener(context, this, effect);
    }
}
