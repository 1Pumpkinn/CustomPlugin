package net.rose.customPlugin.weapon.crimsondaggers;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.OffhandCover;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.api.registry.Customs;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * The Crimson Daggers: a pair of blades that swing slowly and hit lightly. Offhand (F) readies a bleed for the next
 * hit, sneaking + offhand unleashes a barrage of slashes. The abilities are in {@link CrimsonDaggersListener}.
 */
public final class CrimsonDaggers extends CustomWeapon {

    public static final TextColor BLOOD = TextColor.color(0xC4202E);

    private BleedEffect bleed;
    private FlurryEffect flurry;
    private OffhandCover offhandCover;

    public CrimsonDaggers(JavaPlugin plugin) {
        super(plugin, "crimsondaggers", "crimson_daggers", "Crimson Daggers", BLOOD, Material.NETHERITE_SWORD);
    }

    /** Half of a netherite sword once both have Sharpness V. */
    @Override
    protected double meleeDamage() {
        return CrimsonDaggersListener.MELEE_DAMAGE;
    }

    @Override
    protected double attackSpeed() {
        return 2.0;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Your next hit makes the target bleed for 6s"),
                Ability.of("Sneak + Offhand", "A barrage of 10 rapid slashes"));
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> bled out from <killer>'s <weapon>",
                "<killer> cut <victim> to ribbons with the <weapon>",
                "<victim> was carved up by <killer>'s <weapon>");
    }

    @Override
    public Listener createListener(WeaponContext context) {
        this.bleed = new BleedEffect(context.plugin(), context.deaths(), this);
        this.flurry = new FlurryEffect(context.plugin(), context.deaths(), this);
        Customs customs = context.customs();
        this.offhandCover = new OffhandCover(context.plugin(), "crimson_daggers_offhand", "crimson_daggers_hidden",
                Material.NETHERITE_SWORD,
                Component.text("Crimson Daggers", BLOOD).decoration(TextDecoration.ITALIC, false),
                Component.text("The second blade, for show", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        CrimsonDaggersListener listener = new CrimsonDaggersListener(context, this, bleed, flurry, offhandCover);
        offhandCover.start(listener::wantsBlade, stack -> customs.identifyCounted(stack) != null);
        return listener;
    }

    @Override
    public void onDisable() {
        if (bleed != null) bleed.removeAll();
        if (flurry != null) flurry.removeAll();
        if (offhandCover != null) offhandCover.removeAll();
    }
}
