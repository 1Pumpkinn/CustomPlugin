package net.rose.customPlugin.weapon.shadowdagger;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class ShadowDagger extends CustomWeapon {

    public static final TextColor SHADOW = TextColor.color(0x7A4FB5);

    private final JavaPlugin plugin;
    private ShadowDaggerEffect effect;

    public ShadowDagger(JavaPlugin plugin) {
        super(plugin, "shadowdagger", "shadow_dagger", "Shadow Dagger", SHADOW, Material.NETHERITE_SWORD);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(Ability.of("Right-click",
                "Throw the dagger for 1 heart of true damage and 2s of blindness (25s cooldown)"));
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
        this.effect = new ShadowDaggerEffect(plugin, context.deaths());
        return new ShadowDaggerListener(context, this, effect);
    }

    @Override
    public void onDisable() {
        if (effect != null) effect.removeAll();
    }

    @Override
    public int defaultTier() {
        return 1;
    }

    @Override
    public int defaultPrice() {
        return 16;
    }
}
