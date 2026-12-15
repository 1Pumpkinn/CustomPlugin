package net.rose.customPlugin.crate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A crate: its name and key name (text with color codes, see ColorText), the rewards with their weights, and the
 * blocks players right-click to open it. Saved by {@link CrateManager}.
 */
public final class Crate {

    private final String id;
    private String name;
    private String keyName;
    private final List<CrateReward> rewards = new ArrayList<>();
    private final Set<BlockPos> blocks = new LinkedHashSet<>();

    public Crate(String id) {
        this.id = id;
        this.name = "&6&l" + id;
        this.keyName = "&6" + id + " Key";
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

    /** The key's name with color codes. */
    public String keyName() {
        return keyName;
    }

    public void setKeyName(String keyName) {
        this.keyName = keyName;
    }

    public List<CrateReward> rewards() {
        return rewards;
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
