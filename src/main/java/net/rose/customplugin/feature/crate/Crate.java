package net.rose.customplugin.feature.crate;

import net.rose.customplugin.feature.crate.animation.CrateAnimations;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A crate: its name and key name (text with color codes, see ColorText), the rewards with their weights, the
 * guaranteed rewards, the opening animation, the hologram above its blocks, and the blocks players right-click to
 * open it. Saved by {@link CrateManager}.
 */
public final class Crate {

    private final String id;
    private String name;
    private String keyName; // null = made from the crate's name (see keyName())
    private String animation = CrateAnimations.DEFAULT;
    private List<String> hologram = new ArrayList<>(DEFAULT_HOLOGRAM);
    private final List<CrateReward> rewards = new ArrayList<>();
    private final List<CrateGuarantee> guarantees = new ArrayList<>();
    private final Set<BlockPos> blocks = new LinkedHashSet<>();

    /** Hologram lines a new crate starts with. {name} and {key} are replaced by the crate's and the key's name. */
    public static final List<String> DEFAULT_HOLOGRAM = List.of("{name}", "&7Right-click with a key", "&7Left-click to preview");

    public Crate(String id) {
        this.id = id;
        this.name = "&6&l" + id;
    }

    public String id() {
        return id;
    }

    /** The crate's name with color codes. */
    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    /** The first color code of a text: &#RRGGBB, &x&R&R&G&G&B&B or a vanilla color. */
    private static final Pattern FIRST_COLOR = Pattern.compile("[&§](?:#[0-9a-fA-F]{6}|x(?:[&§][0-9a-fA-F]){6}|[0-9a-fA-F])");

    /**
     * The key's name with color codes. Unless one was set with /crate setkeyname, it is the crate's own name (so
     * the same colors, gradient included) followed by " Key" in the crate's first color.
     */
    public String keyName() {
        if (keyName != null) return keyName;
        Matcher color = FIRST_COLOR.matcher(name);
        String first = color.find() ? color.group() : "";
        String bold = name.contains("&l") || name.contains("§l") ? "&l" : "";
        return name + " &r" + first + bold + "Key";
    }

    /** True when the key name was set by hand instead of following the crate's name. */
    public boolean hasCustomKeyName() {
        return keyName != null;
    }

    /** The name saved for the key: null while it follows the crate's name. */
    public String savedKeyName() {
        return keyName;
    }

    /** Sets the key's name; empty or "auto" makes it follow the crate's name again. */
    public void setKeyName(String keyName) {
        this.keyName = keyName == null || keyName.isBlank() || keyName.equalsIgnoreCase("auto") ? null : keyName;
    }

    /** Id of the opening animation (see CrateAnimations). */
    public String animation() {
        return animation;
    }

    public void setAnimation(String animation) {
        this.animation = animation;
    }

    /** The lines floating above the crate blocks, with color codes. Empty = no hologram. Editable. */
    public List<String> hologram() {
        return hologram;
    }

    public void setHologram(List<String> lines) {
        this.hologram = new ArrayList<>(lines);
    }

    public List<CrateReward> rewards() {
        return rewards;
    }

    /** Guaranteed rewards, checked in this order. */
    public List<CrateGuarantee> guarantees() {
        return guarantees;
    }

    /** The guaranteed reward that fires on the opening that brings a player's count to {@code opens}, or null. */
    public CrateGuarantee guaranteeFor(int opens) {
        for (CrateGuarantee guarantee : guarantees) {
            if (guarantee.matches(opens)) return guarantee;
        }
        return null;
    }

    /** How many more openings until the nearest guaranteed reward, after {@code opens} so far; -1 if there is none. */
    public int opensUntilGuarantee(int opens) {
        int nearest = -1;
        for (CrateGuarantee guarantee : guarantees) {
            int left = guarantee.remaining(opens);
            if (left > 0 && (nearest < 0 || left < nearest)) nearest = left;
        }
        return nearest;
    }

    public Set<BlockPos> blocks() {
        return blocks;
    }

    public double totalWeight() {
        double total = 0;
        for (CrateReward reward : rewards) total += reward.weight();
        return total;
    }

    /** How likely the reward is, in percent. */
    public double chancePercent(CrateReward reward) {
        double total = totalWeight();
        return total <= 0 ? 0 : reward.weight() / total * 100.0;
    }

    /** The reward's rarity: the one set on it, or else the one its chance in this crate gives. */
    public Rarity rarityOf(CrateReward reward) {
        return reward.rarity() != null ? reward.rarity() : Rarity.fromChance(chancePercent(reward));
    }

    /** The reward's item with its rarity on the lore, for screens. Never what a player is handed. */
    public ItemStack displayItem(CrateReward reward) {
        return rarityOf(reward).mark(reward.item());
    }

    /** A random reward, the heavier ones more often. Null if the crate has no rewards. */
    public CrateReward pick() {
        if (rewards.isEmpty()) return null;
        double roll = ThreadLocalRandom.current().nextDouble(totalWeight());
        for (CrateReward reward : rewards) {
            roll -= reward.weight();
            if (roll < 0) return reward;
        }
        return rewards.get(rewards.size() - 1);
    }

    public List<CrateReward> view() {
        return Collections.unmodifiableList(rewards);
    }
}
