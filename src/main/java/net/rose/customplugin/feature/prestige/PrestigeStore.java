package net.rose.customplugin.feature.prestige;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Loads and saves prestige-players/&lt;uuid&gt;.yml (progress, balances and private vaults). */
public final class PrestigeStore {

    static final int VAULT_SIZE = 27;

    /** Marks an inventory as a private vault. */
    public static final class Vault implements InventoryHolder {
        final UUID owner;
        private Inventory inventory;

        private Vault(UUID owner) {
            this.owner = owner;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final File folder;
    private final Map<UUID, PrestigeData> cache = new HashMap<>();

    public PrestigeStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "prestige-players");
    }

    PrestigeData get(UUID id) {
        return cache.computeIfAbsent(id, this::load);
    }

    Inventory vault(PrestigeData data, int number) {
        return data.vaults.computeIfAbsent(number, n -> createVault(data.id, n));
    }

    private Inventory createVault(UUID owner, int number) {
        Vault holder = new Vault(owner);
        holder.inventory = Bukkit.createInventory(holder, VAULT_SIZE,
                Component.text("Private Vault " + number, NamedTextColor.DARK_GRAY));
        return holder.inventory;
    }

    private PrestigeData load(UUID id) {
        PrestigeData data = new PrestigeData(id);
        File file = new File(folder, id + ".yml");
        if (!file.exists()) return data;
        AsyncFiles.flush();
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (Exception e) {
            // Never carry on with an empty record: the next save would wipe the player's vaults.
            throw new IllegalStateException("Could not read " + file.getName(), e);
        }
        data.level = yaml.getInt("level");
        data.tokens = yaml.getInt("tokens");
        data.abilityKills = yaml.getInt("ability-kills");
        data.raffleWins = yaml.getInt("raffle-wins");
        data.owedKillTokens = yaml.getInt("owed-kill-tokens");
        data.effects.addAll(yaml.getStringList("effects"));
        data.usedWeapons.addAll(yaml.getStringList("used-weapons"));
        data.challenge.addAll(yaml.getStringList("challenge"));
        data.challengeDone.addAll(yaml.getStringList("challenge-done"));
        ConfigurationSection vaults = yaml.getConfigurationSection("vaults");
        if (vaults != null) {
            for (String key : vaults.getKeys(false)) {
                int number = Integer.parseInt(key);
                List<?> items = vaults.getList(key, List.of());
                Inventory inventory = vault(data, number);
                for (int slot = 0; slot < items.size() && slot < VAULT_SIZE; slot++) {
                    if (items.get(slot) instanceof ItemStack stack) inventory.setItem(slot, stack);
                }
            }
        }
        return data;
    }

    void save(PrestigeData data) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("level", data.level);
        yaml.set("tokens", data.tokens);
        yaml.set("ability-kills", data.abilityKills);
        yaml.set("raffle-wins", data.raffleWins);
        yaml.set("owed-kill-tokens", data.owedKillTokens);
        yaml.set("effects", new ArrayList<>(data.effects));
        yaml.set("used-weapons", new ArrayList<>(data.usedWeapons));
        yaml.set("challenge", new ArrayList<>(data.challenge));
        yaml.set("challenge-done", new ArrayList<>(data.challengeDone));
        data.vaults.forEach((number, inventory) ->
                yaml.set("vaults." + number, Arrays.asList(inventory.getContents())));
        AsyncFiles.write(plugin, new File(folder, data.id + ".yml"), yaml.saveToString());
    }

    /** For /removeweapon: clears matching items out of every player's vaults, offline players included. */
    public int removeFromVaults(Predicate<ItemStack> matcher) {
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files != null) {
            for (File file : files) {
                try {
                    get(UUID.fromString(file.getName().replace(".yml", "")));
                } catch (IllegalArgumentException | IllegalStateException e) {
                    plugin.getLogger().warning("Skipped " + file.getName() + ": " + e.getMessage());
                }
            }
        }
        int removed = 0;
        for (PrestigeData data : cache.values()) {
            boolean changed = false;
            for (Inventory inventory : data.vaults.values()) {
                for (int slot = 0; slot < inventory.getSize(); slot++) {
                    ItemStack stack = inventory.getItem(slot);
                    if (stack == null || !matcher.test(stack)) continue;
                    removed += stack.getAmount();
                    inventory.setItem(slot, null);
                    changed = true;
                }
            }
            if (changed) save(data);
        }
        return removed;
    }

    /** Call before AsyncFiles.shutdown(). */
    public void shutdown() {
        for (PrestigeData data : cache.values()) {
            for (Inventory inventory : data.vaults.values()) {
                new ArrayList<>(inventory.getViewers()).forEach(viewer -> viewer.closeInventory());
            }
            save(data);
        }
    }
}
