package net.rose.customPlugin.weapon.siftspear;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class SiftSpear extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x55FFFF);

    private SiftMarks marks;
    private SiftRecall recall;

    public SiftSpear(JavaPlugin plugin) {
        super(plugin, "siftspear", "sift_spear", "Sift Spear", COLOR, Material.NETHERITE_SPEAR);
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Set an anchor, use again within 10s to return, heal 1 heart, knock enemies back and teleport marked players and mobs back with you"),
                Ability.passive("Hits mark players and mobs with a glow, lasting until you use the recall or they die or enter spawn"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        marks = new SiftMarks(context.plugin());
        recall = new SiftRecall(context.plugin(), marks);
        return new SiftSpearListener(context, this, marks, recall);
    }

    @Override
    public void onDisable() {
        if (recall != null) recall.shutdown();
        if (marks != null) marks.shutdown();
    }

    @Override
    public int defaultTier() {
        return 3;
    }

    @Override
    public int defaultPrice() {
        return 16;
    }
}
