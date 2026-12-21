package net.rose.customPlugin.weapon.christmastreemace;

import net.kyori.adventure.text.format.TextColor;
import net.rose.customPlugin.api.Ability;
import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponContext;
import net.rose.customPlugin.weapon.metalicmace.ChainEffects;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The day 25 advent calendar reward. Its offhand ability picks a random gift (movement, damage or defensive); pressing it again
 * uses the gift and starts the 120s cooldown: see {@link ChristmasTreeMaceListener}.
 */
public final class ChristmasTreeMace extends CustomWeapon {

    public static final TextColor COLOR = TextColor.color(0x1BBE55);

    private final JavaPlugin plugin;
    private ChainEffects chains;
    private OrnamentChain ornament;
    private StarBlast star;
    private GiftWrap gift;

    public ChristmasTreeMace(JavaPlugin plugin) {
        super(plugin, "christmastreemace", "christmas_tree_mace", "Christmas Tree Mace", COLOR, Material.MACE);
        this.plugin = plugin;
    }

    @Override
    public List<Ability> abilities() {
        return List.of(
                Ability.offhand("Pick a random gift, then press again to use it (" + ChristmasTreeMaceListener.COOLDOWN_MS / 1000 + "s cooldown, starts when used)"),
                Ability.of("Movement", "Ornament chain: chains you to the block you look at and pulls you there"),
                Ability.of("Damage", "North Star: a massive star that explodes on impact, "
                        + (int) (StarBlast.CENTER_DAMAGE / 2) + " hearts in the middle down to "
                        + (int) (StarBlast.EDGE_DAMAGE / 2) + " at the edge"),
                Ability.of("Defensive", "Present: wraps you up for " + GiftWrap.DURATION_TICKS / 20
                        + "s, nothing can hurt you but you can't move"));
    }

    @Override
    public Listener createListener(WeaponContext context) {
        String deathKey = key().getKey();
        this.chains = new ChainEffects(plugin);
        this.ornament = new OrnamentChain(plugin, chains);
        this.star = new StarBlast(plugin, context.deaths(), deathKey);
        this.gift = new GiftWrap(plugin);
        return new ChristmasTreeMaceListener(context, this, ornament, star, gift);
    }

    @Override
    public List<String> deathMessages() {
        return List.of(
                "<victim> was blown away by <killer>'s <weapon>",
                "<killer> gave <victim> a gift they couldn't survive with the <weapon>",
                "<victim> was left on the naughty list by <killer>'s <weapon>");
    }

    @Override
    public void onDisable() {
        if (ornament != null) ornament.shutdown();
        if (star != null) star.shutdown();
        if (gift != null) gift.shutdown();
        if (chains != null) chains.shutdown();
    }

    @Override
    public boolean soldInShop() {
        return false;
    }

    @Override
    public boolean limited() {
        return true;
    }

    @Override
    public boolean namedRewardAllowed() {
        return false;
    }

    @Override
    protected Set<String> skippedEnchants() {
        return Set.of("fire_aspect");
    }

    @Override
    protected Map<String, Integer> enchantLevels() {
        return Map.of("wind_burst", 1);
    }

    @Override
    public int defaultTier() {
        return 1;
    }
}
