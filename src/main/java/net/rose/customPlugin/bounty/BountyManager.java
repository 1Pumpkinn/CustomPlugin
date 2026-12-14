package net.rose.customPlugin.bounty;

import net.rose.customPlugin.weapon.killtoken.KillToken;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The bounties and the kill tokens they hold (bounties.yml). Tokens put on a head leave the placer's inventory and are
 * kept here until someone claims the bounty. Tokens that can't be handed over at once (full inventory, dead or offline
 * player) are "owed" and wait for the player at the Bounty Board, so none are ever lost.
 */
public final class BountyManager {

    /** One wanted player: who put how many tokens on them. */
    public static final class Bounty {
        private final UUID target;
        private String name;
        private final Map<UUID, Integer> contributions = new LinkedHashMap<>();
        /** When tokens were last added (epoch millis). Every addition restarts the expiry clock. */
        private long updated;

        private Bounty(UUID target, String name, long updated) {
            this.target = target;
            this.name = name;
            this.updated = updated;
        }

        public UUID target() {
            return target;
        }

        public String name() {
            return name;
        }

        public int total() {
            return contributions.values().stream().mapToInt(Integer::intValue).sum();
        }

        public long updated() {
            return updated;
        }

        public int contributionOf(UUID placer) {
            return contributions.getOrDefault(placer, 0);
        }
    }

    private static final int STACK = 64;

    private final JavaPlugin plugin;
    private final KillToken killToken;
    private final File file;
    private final Map<UUID, Bounty> bounties = new HashMap<>();
    private final Map<UUID, Integer> owed = new HashMap<>();

    public BountyManager(JavaPlugin plugin, KillToken killToken) {
        this.plugin = plugin;
        this.killToken = killToken;
        this.file = new File(plugin.getDataFolder(), "bounties.yml");
        load();
    }

    /** Days a bounty lasts without anyone adding to it; 0 or less turns expiry off. */
    public int expireDays() {
        return plugin.getConfig().getInt("bounty.expire-days", 7);
    }

    /** Milliseconds until the bounty expires, or -1 if bounties never expire. */
    public long remainingMillis(Bounty bounty) {
        int days = expireDays();
        if (days <= 0) return -1;
        return Math.max(0, bounty.updated + days * 86_400_000L - System.currentTimeMillis());
    }

    /**
     * Removes every bounty nobody has added to for {@link #expireDays()} days and gives each placer their own tokens
     * back (waiting at the Bounty Board if they can't take them yet). Returns the bounties that expired.
     */
    public List<Bounty> expireOld() {
        List<Bounty> expired = new ArrayList<>();
        if (expireDays() <= 0) return expired;
        for (Bounty bounty : new ArrayList<>(bounties.values())) {
            if (remainingMillis(bounty) == 0) {
                Bounty removed = bounties.get(bounty.target);
                refund(bounty.target);
                if (removed != null) expired.add(removed);
            }
        }
        return expired;
    }

    public int minimum() {
        return Math.max(1, plugin.getConfig().getInt("bounty.minimum", 1));
    }

    /** Every bounty, biggest first. */
    public List<Bounty> all() {
        List<Bounty> list = new ArrayList<>(bounties.values());
        list.sort(Comparator.comparingInt(Bounty::total).reversed().thenComparing(Bounty::name));
        return list;
    }

    public Bounty get(UUID target) {
        return bounties.get(target);
    }

    public int tokensOf(Player player) {
        return killToken.count(player.getInventory());
    }

    /**
     * Takes the tokens from the placer and puts them on the target. Anyone but the target can add to an existing
     * bounty; the wanted player can never add to their own. False (nothing taken) if that isn't allowed.
     */
    public boolean place(Player placer, UUID target, String targetName, int amount) {
        if (placer.getUniqueId().equals(target) || amount < minimum()) return false;
        if (!killToken.take(placer.getInventory(), amount)) return false;

        long now = System.currentTimeMillis();
        Bounty bounty = bounties.computeIfAbsent(target, id -> new Bounty(id, targetName, now));
        bounty.name = targetName;
        bounty.updated = now; // adding tokens restarts the weekly clock
        bounty.contributions.merge(placer.getUniqueId(), amount, Integer::sum);
        save();
        return true;
    }

    /** Ends the bounty on {@code target} and pays all of it to the killer. Returns the tokens paid (0 if none). */
    public int claim(UUID target, Player killer) {
        Bounty bounty = bounties.remove(target);
        if (bounty == null) return 0;
        int total = bounty.total();
        owed.merge(killer.getUniqueId(), total, Integer::sum);
        collect(killer); // saves
        return total;
    }

    /** Removes the bounty and gives everyone their own tokens back. Returns the tokens refunded. */
    public int refund(UUID target) {
        Bounty bounty = bounties.remove(target);
        if (bounty == null) return 0;
        bounty.contributions.forEach((placer, amount) -> owed.merge(placer, amount, Integer::sum));
        save();
        for (UUID placer : bounty.contributions.keySet()) {
            Player online = plugin.getServer().getPlayer(placer);
            if (online != null) collect(online);
        }
        return bounty.total();
    }

    public int owedTo(UUID player) {
        return owed.getOrDefault(player, 0);
    }

    /** Hands the player as many of their owed tokens as fit; the rest stays owed. Returns how many were given. */
    public int collect(Player player) {
        int due = owedTo(player.getUniqueId());
        int given = 0;
        // A dead player's inventory is about to be dropped or wiped, so nothing is put in it.
        if (player.isOnline() && !player.isDead() && player.getHealth() > 0) {
            while (given < due) {
                int amount = Math.min(STACK, due - given);
                Map<Integer, ItemStack> left = player.getInventory().addItem(killToken.create(amount));
                int rejected = left.values().stream().mapToInt(ItemStack::getAmount).sum();
                given += amount - rejected;
                if (rejected > 0) break;
            }
        }
        if (due - given <= 0) owed.remove(player.getUniqueId());
        else owed.put(player.getUniqueId(), due - given);
        save();
        return given;
    }

    // ---- storage ----------------------------------------------------------------------------------------------------

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            // Keep the unreadable file: the next save would otherwise overwrite everyone's tokens with nothing.
            File broken = new File(file.getParentFile(), "bounties-broken-" + System.currentTimeMillis() + ".yml");
            plugin.getLogger().severe("Could not read bounties.yml, keeping a copy as " + broken.getName() + ": " + e.getMessage());
            try {
                Files.copy(file.toPath(), broken.toPath());
            } catch (IOException copy) {
                plugin.getLogger().severe("Could not copy bounties.yml: " + copy.getMessage());
            }
            return;
        }

        ConfigurationSection wanted = yaml.getConfigurationSection("bounties");
        if (wanted != null) {
            for (String key : wanted.getKeys(false)) {
                UUID target = parse(key);
                ConfigurationSection from = wanted.getConfigurationSection(key + ".from");
                if (target == null || from == null) continue;
                // Bounties saved before expiry existed start their clock now rather than expiring at once.
                Bounty bounty = new Bounty(target, wanted.getString(key + ".name", "Unknown"),
                        wanted.getLong(key + ".updated", System.currentTimeMillis()));
                for (String placer : from.getKeys(false)) {
                    UUID id = parse(placer);
                    int amount = from.getInt(placer);
                    if (id != null && amount > 0) bounty.contributions.put(id, amount);
                }
                if (bounty.total() > 0) bounties.put(target, bounty);
            }
        }
        ConfigurationSection waiting = yaml.getConfigurationSection("owed");
        if (waiting != null) {
            for (String key : waiting.getKeys(false)) {
                UUID id = parse(key);
                if (id != null && waiting.getInt(key) > 0) owed.put(id, waiting.getInt(key));
            }
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Bounty bounty : bounties.values()) {
            String path = "bounties." + bounty.target;
            yaml.set(path + ".name", bounty.name);
            yaml.set(path + ".updated", bounty.updated);
            bounty.contributions.forEach((placer, amount) -> yaml.set(path + ".from." + placer, amount));
        }
        owed.forEach((player, amount) -> yaml.set("owed." + player, amount));
        try {
            plugin.getDataFolder().mkdirs();
            File temp = new File(plugin.getDataFolder(), "bounties.yml.tmp");
            yaml.save(temp);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save bounties.yml: " + e.getMessage());
        }
    }

    private static UUID parse(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
