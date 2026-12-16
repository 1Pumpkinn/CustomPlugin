package net.rose.customPlugin.crate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.crate.animation.CrateAnimations;
import net.rose.customPlugin.util.ColorText;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Every crate (saved in crates.yml), the blocks that open them and the physical keys. Rewards are saved as the
 * item's full bytes, so custom weapons and anything else with data on it come back exactly as they were added.
 */
public final class CrateManager {

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_-]{1,32}");

    /** A key of a crate listed in crates.key-models gets the item model customplugin:crate_key_<crate id>. */
    private static final String KEY_MODEL_PREFIX = "crate_key_";

    private final JavaPlugin plugin;
    private final File file;
    private final NamespacedKey keyTag;
    private final Map<String, Crate> crates = new LinkedHashMap<>();
    private final Map<BlockPos, String> byBlock = new HashMap<>();
    private final CratePlayerData stats;
    private final CrateClaims claims;
    private CrateDisplay display; // null until net.rose.customPlugin.CustomPlugin hooks it up

    public CrateManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "crates.yml");
        this.keyTag = new NamespacedKey(plugin, "crate_key");
        this.stats = new CratePlayerData(plugin);
        this.claims = new CrateClaims(plugin);
        load();
    }

    /** How often each player opened each crate. */
    public CratePlayerData stats() {
        return stats;
    }

    /** Prizes and keys that did not fit in a player's inventory, waiting in /claim. */
    public CrateClaims claims() {
        return claims;
    }

    /** The holograms above crate blocks keep in step with the crates from here on. */
    public void setDisplay(CrateDisplay display) {
        this.display = display;
    }

    /** Saves, and redraws the hologram of this crate (call after changing its name or hologram lines). */
    public void changed(Crate crate) {
        save();
        if (display != null) display.refresh(crate);
    }

    /** Writes everything to disk (server stopping). */
    public void shutdown() {
        save();
        stats.flush();
        claims.save();
    }

    // ---- storage ----------------------------------------------------------------------------------------------------

    public void load() {
        readFile();
        if (display != null) display.refreshAll();
    }

    private void readFile() {
        crates.clear();
        byBlock.clear();
        if (!file.exists()) return;

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("crates");
        if (section == null) return;

        for (String id : section.getKeys(false)) {
            ConfigurationSection saved = section.getConfigurationSection(id);
            if (saved == null) continue;

            Crate crate = new Crate(id);
            crate.setName(saved.getString("name", crate.name()));
            String savedKeyName = saved.getString("key-name");
            // The old default ("&6<id> Key") counts as "not set", so those crates take the new look from their name.
            if (savedKeyName != null && !savedKeyName.equals("&6" + id + " Key")) crate.setKeyName(savedKeyName);
            String animation = saved.getString("animation", CrateAnimations.DEFAULT);
            crate.setAnimation(CrateAnimations.exists(animation) ? animation.toLowerCase(Locale.ROOT) : CrateAnimations.DEFAULT);
            if (saved.contains("hologram")) crate.setHologram(saved.getStringList("hologram"));

            ConfigurationSection guarantees = saved.getConfigurationSection("guarantees");
            if (guarantees != null) {
                List<String> order = new ArrayList<>(guarantees.getKeys(false));
                order.sort((a, b) -> Integer.compare(parseIndex(a), parseIndex(b)));
                for (String index : order) {
                    ConfigurationSection entry = guarantees.getConfigurationSection(index);
                    if (entry == null) continue;
                    ItemStack item = decode(entry.getString("item"));
                    if (item == null) {
                        plugin.getLogger().warning("crates.yml: crate " + id + " guarantee " + index + " could not be read, skipped.");
                        continue;
                    }
                    crate.guarantees().add(new CrateGuarantee(entry.getInt("opens", 1), entry.getBoolean("repeat", false), item));
                }
            }

            ConfigurationSection rewards = saved.getConfigurationSection("rewards");
            if (rewards != null) {
                List<String> order = new ArrayList<>(rewards.getKeys(false));
                order.sort((a, b) -> Integer.compare(parseIndex(a), parseIndex(b)));
                for (String index : order) {
                    ConfigurationSection entry = rewards.getConfigurationSection(index);
                    if (entry == null) continue;
                    ItemStack item = decode(entry.getString("item"));
                    if (item == null) {
                        plugin.getLogger().warning("crates.yml: crate " + id + " reward " + index + " could not be read, skipped.");
                        continue;
                    }
                    crate.rewards().add(new CrateReward(item, entry.getDouble("weight", 1.0), Rarity.parse(entry.getString("rarity"))));
                }
            }

            for (String text : saved.getStringList("blocks")) {
                BlockPos pos = BlockPos.parse(text);
                if (pos == null) continue;
                crate.blocks().add(pos);
                byBlock.put(pos, id);
            }
            crates.put(id, crate);
        }
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Crate crate : crates.values()) {
            String path = "crates." + crate.id();
            yaml.set(path + ".name", crate.name());
            if (crate.hasCustomKeyName()) yaml.set(path + ".key-name", crate.savedKeyName());
            yaml.set(path + ".animation", crate.animation());
            yaml.set(path + ".hologram", crate.hologram());
            int guaranteeIndex = 0;
            for (CrateGuarantee guarantee : crate.guarantees()) {
                yaml.set(path + ".guarantees." + guaranteeIndex + ".opens", guarantee.opens());
                yaml.set(path + ".guarantees." + guaranteeIndex + ".repeat", guarantee.repeat());
                yaml.set(path + ".guarantees." + guaranteeIndex + ".item", encode(guarantee.item()));
                guaranteeIndex++;
            }
            List<String> blocks = new ArrayList<>();
            for (BlockPos pos : crate.blocks()) blocks.add(pos.serialize());
            yaml.set(path + ".blocks", blocks);
            int index = 0;
            for (CrateReward reward : crate.rewards()) {
                yaml.set(path + ".rewards." + index + ".weight", reward.weight());
                yaml.set(path + ".rewards." + index + ".item", encode(reward.item()));
                if (reward.rarity() != null) yaml.set(path + ".rewards." + index + ".rarity", reward.rarity().name());
                index++;
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save crates.yml: " + e.getMessage());
        }
    }

    private static int parseIndex(String key) {
        try {
            return Integer.parseInt(key);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    static String encode(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    static ItemStack decode(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(text));
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- crates -----------------------------------------------------------------------------------------------------

    public static boolean validId(String id) {
        return VALID_ID.matcher(id).matches();
    }

    public Collection<Crate> all() {
        return Collections.unmodifiableCollection(crates.values());
    }

    public Crate get(String id) {
        return id == null ? null : crates.get(id.toLowerCase(Locale.ROOT));
    }

    /** Makes a new crate, or returns null if the id is taken or not valid. */
    public Crate create(String id) {
        String key = id.toLowerCase(Locale.ROOT);
        if (!validId(key) || crates.containsKey(key)) return null;
        Crate crate = new Crate(key);
        crates.put(key, crate);
        save();
        return crate;
    }

    public boolean delete(String id) {
        Crate crate = crates.remove(id.toLowerCase(Locale.ROOT));
        if (crate == null) return false;
        for (BlockPos pos : crate.blocks()) {
            byBlock.remove(pos);
            if (display != null) display.remove(pos);
        }
        stats.forget(crate.id());
        save();
        return true;
    }

    // ---- crate blocks -----------------------------------------------------------------------------------------------

    /** The crate that opens at this block, or null. */
    public Crate at(Block block) {
        if (block == null) return null;
        String id = byBlock.get(BlockPos.of(block));
        return id == null ? null : crates.get(id);
    }

    /** Makes the block open the crate (it stops opening whatever crate it opened before). */
    public void bind(Crate crate, Block block) {
        BlockPos pos = BlockPos.of(block);
        String old = byBlock.put(pos, crate.id());
        if (old != null && !old.equals(crate.id())) {
            Crate oldCrate = crates.get(old);
            if (oldCrate != null) oldCrate.blocks().remove(pos);
        }
        crate.blocks().add(pos);
        save();
        if (display != null) {
            display.remove(pos);
            display.spawn(crate, pos);
        }
    }

    /** Stops the block opening a crate. Returns the crate it opened, or null if it opened none. */
    public Crate unbind(Block block) {
        BlockPos pos = BlockPos.of(block);
        String id = byBlock.remove(pos);
        if (id == null) return null;
        Crate crate = crates.get(id);
        if (crate != null) crate.blocks().remove(pos);
        if (display != null) display.remove(pos);
        save();
        return crate;
    }

    // ---- keys -------------------------------------------------------------------------------------------------------

    public ItemStack createKey(Crate crate, int amount) {
        ItemStack item = new ItemStack(Material.TRIPWIRE_HOOK, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = item.getItemMeta();
        meta.displayName(ColorText.parse(crate.keyName()));
        meta.lore(List.of(
                Component.text("Right-click the ", NamedTextColor.GRAY).append(ColorText.parse(crate.name()))
                        .append(Component.text(" crate to open it", NamedTextColor.GRAY))
                        .decoration(TextDecoration.ITALIC, false)));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(keyTag, PersistentDataType.STRING, crate.id());

        // Data for a custom key texture (see "Custom key textures" in docs/CRATES.md). Without a resource pack that
        // uses it the key still looks like a tripwire hook.
        CustomModelDataComponent model = meta.getCustomModelDataComponent();
        model.setStrings(List.of(crate.id()));
        meta.setCustomModelDataComponent(model);
        if (plugin.getConfig().getStringList("crates.key-models").contains(crate.id())) {
            meta.setItemModel(new NamespacedKey(plugin, KEY_MODEL_PREFIX + crate.id()));
        }

        item.setItemMeta(meta);
        return item;
    }

    /** The id of the crate this key opens, or null if the item is not a crate key. */
    public String keyCrateId(ItemStack item) {
        if (item == null || item.getType() != Material.TRIPWIRE_HOOK || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyTag, PersistentDataType.STRING);
    }

    public boolean isKey(ItemStack item) {
        return keyCrateId(item) != null;
    }

    public boolean isKeyOf(ItemStack item, Crate crate) {
        return crate.id().equals(keyCrateId(item));
    }
}
