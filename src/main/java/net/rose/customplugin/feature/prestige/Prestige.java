package net.rose.customplugin.feature.prestige;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.feature.killeffect.KillEffects;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** The rules: what each level needs, what it gives, and ranking up. */
public final class Prestige implements KillEffects.Purchases {

    /** {@code weapon} is the id of the weapon a challenge goal asks for, otherwise null. */
    record Goal(String label, long have, long need, Material icon, String weapon) {
        boolean done() {
            return have >= need;
        }
    }

    final JavaPlugin plugin;
    final PrestigeStore store;
    final WeaponManager weapons;
    private final Predicate<String> inShop;

    public Prestige(JavaPlugin plugin, PrestigeStore store, WeaponManager weapons, Predicate<String> inShop) {
        this.plugin = plugin;
        this.store = store;
        this.weapons = weapons;
        this.inShop = inShop;
    }

    @Override
    public int points(Player player) {
        return effectPoints(player);
    }

    @Override
    public List<String> bought(Player player) {
        return List.copyOf(data(player).effects);
    }

    @Override
    public void buy(Player player, String id) {
        PrestigeData data = data(player);
        data.effects.add(id);
        store.save(data);
    }

    PrestigeData data(Player player) {
        return store.get(player.getUniqueId());
    }

    int maxLevel() {
        int level = 0;
        while (section(level + 1) != null) level++;
        return level;
    }

    private ConfigurationSection section(int level) {
        return plugin.getConfig().getConfigurationSection("prestige.levels." + level);
    }

    private int requirement(int level, String name) {
        return plugin.getConfig().getInt("prestige.levels." + level + ".requirements." + name);
    }

    private int reward(int level, String name) {
        return plugin.getConfig().getInt("prestige.levels." + level + ".rewards." + name);
    }

    /** Kill tokens off a weapon of this tier, from every level the player has reached. */
    public int discount(Player player, int tier) {
        int total = 0;
        for (int level = 1; level <= data(player).level; level++) total += reward(level, "discounts." + tier);
        return total;
    }

    public int effectPoints(Player player) {
        int total = 0;
        for (int level = 1; level <= data(player).level; level++) total += reward(level, "effect-points");
        return total;
    }

    private List<String> shopWeapons() {
        List<String> ids = new ArrayList<>();
        for (CustomWeapon weapon : weapons.all()) {
            if (inShop.test(weapon.id())) ids.add(weapon.id());
        }
        return ids;
    }

    /** Gives the player their random weapons once their next level asks for the challenge; swaps out disabled ones. */
    void rollChallenge(Player player) {
        PrestigeData data = data(player);
        if (!plugin.getConfig().getBoolean("prestige.levels." + (data.level + 1) + ".requirements.weapon-challenge")) return;
        List<String> pool = shopWeapons();
        pool.removeAll(plugin.getConfig().getStringList("prestige.challenge.exclude"));
        boolean changed = data.challenge.removeIf(id -> !pool.contains(id) && !data.challengeDone.contains(id));
        pool.removeAll(data.challenge);
        Collections.shuffle(pool);
        int wanted = plugin.getConfig().getInt("prestige.challenge.weapons", 5);
        for (int i = 0; data.challenge.size() < wanted && i < pool.size(); i++) {
            data.challenge.add(pool.get(i));
            changed = true;
        }
        if (changed) store.save(data);
    }

    String weaponName(String id) {
        CustomWeapon weapon = weapons.byId(id);
        return weapon == null ? id : weapon.displayName();
    }

    /** The goals of the player's next level (empty at the top level). */
    List<Goal> goals(Player player) {
        PrestigeData data = data(player);
        int next = data.level + 1;
        List<Goal> goals = new ArrayList<>();
        if (section(next) == null) return goals;
        rollChallenge(player);

        add(goals, "Hours played", player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 72_000L, requirement(next, "playtime-hours"), Material.CLOCK);
        add(goals, "Players killed", player.getStatistic(Statistic.PLAYER_KILLS), requirement(next, "player-kills"), Material.IRON_SWORD);
        add(goals, "Ability kills", data.abilityKills, requirement(next, "ability-kills"), Material.BLAZE_POWDER);
        add(goals, "50/50 raffles won", data.raffleWins, requirement(next, "raffle-wins"), Material.GOLD_INGOT);
        if (plugin.getConfig().getBoolean("prestige.levels." + next + ".requirements.use-all-shop-weapons")) {
            List<String> shop = shopWeapons();
            add(goals, "Shop weapons used", shop.stream().filter(data.usedWeapons::contains).count(), shop.size(), Material.CHEST);
        }
        if (plugin.getConfig().getBoolean("prestige.levels." + next + ".requirements.weapon-challenge")) {
            for (String id : data.challenge) {
                goals.add(new Goal("Kill with " + weaponName(id), data.challengeDone.contains(id) ? 1 : 0, 1,
                        Material.DIAMOND_SWORD, id));
            }
        }
        return goals;
    }

    private static void add(List<Goal> goals, String label, long have, long need, Material icon) {
        if (need > 0) goals.add(new Goal(label, have, need, icon, null));
    }

    /** What a level gives, as short lines for the menu. */
    List<String> rewardText(int level) {
        List<String> lines = new ArrayList<>();
        count(lines, reward(level, "effect-points"), "kill effect point(s)");
        count(lines, reward(level, "tokens"), "Prestige Token(s)");
        ConfigurationSection discounts = plugin.getConfig()
                .getConfigurationSection("prestige.levels." + level + ".rewards.discounts");
        if (discounts != null) {
            for (String tier : discounts.getKeys(false)) {
                lines.add(discounts.getInt(tier) + " kill tokens off tier " + tier + " weapons");
            }
        }
        return lines;
    }

    private static void count(List<String> lines, int amount, String what) {
        if (amount > 0) lines.add(amount + " " + what);
    }

    /** Shop weapons the player still has to use. */
    List<String> unusedWeapons(Player player) {
        List<String> names = new ArrayList<>();
        for (String id : shopWeapons()) {
            if (!data(player).usedWeapons.contains(id)) names.add(weaponName(id));
        }
        return names;
    }

    boolean rankUp(Player player) {
        List<Goal> goals = goals(player);
        if (goals.isEmpty() || !goals.stream().allMatch(Goal::done)) return false;
        setLevel(player, data(player).level + 1);
        plugin.getServer().broadcast(Component.text(player.getName() + " reached Prestige " + data(player).level + "!",
                NamedTextColor.GOLD));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        return true;
    }

    /**
     * Wipes the player's prestige progress: level, Prestige Tokens, bought kill effects and goal progress. Private
     * vault items and unclaimed raffle winnings stay. Works for offline players.
     */
    void reset(UUID id) {
        PrestigeData data = store.get(id);
        data.level = 0;
        data.tokens = 0;
        data.abilityKills = 0;
        data.raffleWins = 0;
        data.effects.clear();
        data.usedWeapons.clear();
        data.challenge.clear();
        data.challengeDone.clear();
        store.save(data);
    }

    /** Sets the level, paying out the rewards of every level passed on the way up. */
    void setLevel(Player player, int level) {
        PrestigeData data = data(player);
        for (int reached = data.level + 1; reached <= level; reached++) {
            data.tokens += reward(reached, "tokens");
        }
        data.level = level;
        store.save(data);
        rollChallenge(player);
    }
}
