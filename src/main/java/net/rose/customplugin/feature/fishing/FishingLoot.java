package net.rose.customplugin.feature.fishing;

import net.rose.customplugin.api.CustomWeapon;
import net.rose.customplugin.api.registry.DisabledWeapons;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.util.AsyncFiles;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customplugin.feature.crate.Crate;
import net.rose.customplugin.feature.crate.CrateManager;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * What a catch can turn into (saved in fishing-loot.yml). Every catch picks one entry, the heavier ones more often.
 * Ops can change the table in game with {@code /fishLootable}: drop any item on the screen, including a crate key
 * (it is saved as "a key of that crate", so renaming the key or giving it a texture later carries over).
 *
 * <p>The first start writes a default table. Entries are saved as item bytes when they carry custom data and as a
 * plain material otherwise, so fishing-loot.yml can also be edited by hand.
 */
public final class FishingLoot {

    private final JavaPlugin plugin;
    private final File file;
    private final CrateManager crates;
    private final KillToken killToken;
    private final List<LootEntry> entries = new ArrayList<>();
    private final Set<String> warnedCrates = new HashSet<>();
    private final WeaponRegistry weapons;
    private final DisabledWeapons disabled;
    /** Fishable weapons already put in the table once, so one that was removed by hand stays removed. */
    private final Set<String> addedWeapons = new LinkedHashSet<>();

    public FishingLoot(JavaPlugin plugin, CrateManager crates, KillToken killToken, WeaponRegistry weapons,
                       DisabledWeapons disabled) {
        this.weapons = weapons;
        this.disabled = disabled;
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "fishing-loot.yml");
        this.crates = crates;
        this.killToken = killToken;
        load();
    }

    public List<LootEntry> view() {
        return Collections.unmodifiableList(entries);
    }

    public int size() {
        return entries.size();
    }

    public LootEntry get(int index) {
        return entries.get(index);
    }

    public void set(int index, LootEntry entry) {
        entries.set(index, entry);
        save();
    }

    public void remove(int index) {
        entries.remove(index);
        save();
    }

    /**
     * Adds an item as a new entry with weight 1. A crate key becomes "a key of that crate", a Kill Token a Kill Token
     * entry, anything else the item itself (one of it; set how many with the amount).
     */
    public LootEntry add(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        LootEntry entry;
        String crateId = crates.keyCrateId(stack);
        if (crateId != null) {
            entry = LootEntry.crateKey(crateId, 1, 1, 1.0);
        } else if (killToken.isKillToken(stack)) {
            entry = LootEntry.killToken(1, 1, 1.0);
        } else {
            ItemStack single = stack.clone();
            single.setAmount(1);
            entry = LootEntry.item(single, 1, 1, 1.0);
        }
        entries.add(entry);
        save();
        return entry;
    }

    /** Whether a catch can turn into this entry right now (a key entry needs its crate to exist). */
    public boolean usable(LootEntry entry) {
        if (entry.kind() == LootEntry.Kind.ITEM) {
            CustomWeapon weapon = weapons.weaponOf(entry.item());
            if (weapon != null && disabled.isDisabled(weapon.id())) return false; // /customweapon disable
        }
        if (entry.kind() != LootEntry.Kind.CRATE_KEY) return true;
        return crates.get(entry.crateId()) != null;
    }

    public double totalWeight() {
        double total = 0;
        for (LootEntry entry : entries) {
            if (usable(entry)) total += entry.weight();
        }
        return total;
    }

    /** How likely a catch is this entry, in percent (0 for an entry that can't be caught right now). */
    public double chancePercent(LootEntry entry) {
        if (!usable(entry)) return 0;
        double total = totalWeight();
        return total <= 0 ? 0 : entry.weight() / total * 100.0;
    }

    /** The entry as a player would get it (one of it), for screens. */
    public ItemStack display(LootEntry entry) {
        ItemStack made = make(entry, 1);
        if (made != null) return made;
        ItemStack missing = new ItemStack(Material.BARRIER);
        missing.editMeta(meta -> meta.displayName(Component.text("Missing crate: " + entry.crateId(), NamedTextColor.RED)
                .decoration(TextDecoration.ITALIC, false)));
        return missing;
    }

    /** A random catch, or null if the table has nothing that can be caught (the vanilla catch is then left alone). */
    public ItemStack roll() {
        LootEntry picked = pick();
        return picked == null ? null : make(picked, randomAmount(picked));
    }

    /** A random amount from the entry's range. */
    public int randomAmount(LootEntry entry) {
        return entry.min() == entry.max() ? entry.min() : ThreadLocalRandom.current().nextInt(entry.min(), entry.max() + 1);
    }

    /** Whether a caught item is worth telling the player about (anything but a plain vanilla item). */
    public boolean worthAnnouncing(LootEntry entry) {
        return entry.kind() != LootEntry.Kind.ITEM || entry.item().hasItemMeta();
    }

    /** The entry a roll lands on (heavier entries more often), or null if none can be caught. */
    public LootEntry pick() {
        double total = totalWeight();
        if (total <= 0) return null;
        double roll = ThreadLocalRandom.current().nextDouble(total);
        LootEntry last = null;
        for (LootEntry entry : entries) {
            if (!usable(entry)) continue;
            last = entry;
            roll -= entry.weight();
            if (roll < 0) return entry;
        }
        return last;
    }

    /** Makes the entry's item. Null for a key whose crate does not exist (the config names it once in the log). */
    public ItemStack make(LootEntry entry, int amount) {
        switch (entry.kind()) {
            case KILL_TOKEN:
                return killToken.create(Math.max(1, amount));
            case CRATE_KEY: {
                Crate crate = crates.get(entry.crateId());
                if (crate == null) {
                    if (warnedCrates.add(entry.crateId())) {
                        plugin.getLogger().warning("[fishing] fishing-loot.yml has a key of the crate '" + entry.crateId()
                                + "' but there is no such crate; that entry can't be caught until it exists.");
                    }
                    return null;
                }
                return crates.createKey(crate, amount);
            }
            default: {
                ItemStack item = entry.item();
                if (item == null) return null;
                item.setAmount(Math.max(1, Math.min(amount, item.getMaxStackSize())));
                return item;
            }
        }
    }

    /** Reads fishing-loot.yml; writes the default table first if there is no file yet. */
    public void load() {
        AsyncFiles.flush(); // /fishLootable reload must not read a file that is about to be replaced
        entries.clear();
        warnedCrates.clear();
        addedWeapons.clear();
        if (!file.exists()) {
            addDefaults();
            save();
            return;
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        addedWeapons.addAll(yaml.getStringList("added-weapons"));
        int index = 0;
        boolean skipped = false;
        for (Map<?, ?> map : yaml.getMapList("entries")) {
            index++;
            LootEntry entry = parse(map);
            if (entry == null) {
                plugin.getLogger().warning("[fishing] fishing-loot.yml: entry " + index + " could not be read, skipped.");
                skipped = true;
                continue;
            }
            entries.add(entry);
        }
        // Saving rewrites the whole file, so a file that did not read cleanly is left for the owner to fix first.
        if (yaml.contains("entries") && !skipped && addFishableWeapons()) save();
    }

    /** Adds each fishable weapon that was never added before. Returns whether anything changed. */
    private boolean addFishableWeapons() {
        boolean changed = false;
        for (String id : weapons.ids()) {
            ItemStack item = weapons.create(id);
            CustomWeapon weapon = weapons.weaponOf(item);
            if (weapon == null || weapon.fishingWeight() <= 0 || !addedWeapons.add(id)) continue;
            changed = true;
            boolean listed = entries.stream().anyMatch(entry ->
                    entry.kind() == LootEntry.Kind.ITEM && weapons.weaponOf(entry.item()) == weapon);
            if (!listed) entries.add(LootEntry.item(item, 1, 1, weapon.fishingWeight()));
        }
        return changed;
    }

    /** Puts the default table back (and saves it). */
    public void resetToDefaults() {
        entries.clear();
        warnedCrates.clear();
        addedWeapons.clear();
        addDefaults();
        save();
    }

    /**
     * The default table, as weights that are about percents: cod and salmon 31 each, pufferfish and tropical fish 15
     * each, Kill Tokens (1-8) 7.93 and the crate keys bronze 0.5, silver 0.1 and gold 0.01. They add up to 100.54, so
     * each chance is a hair under its number. Fishable weapons are added on top, which lowers every chance a little.
     */
    private void addDefaults() {
        entries.add(LootEntry.item(new ItemStack(Material.COD), 1, 1, 31));
        entries.add(LootEntry.item(new ItemStack(Material.SALMON), 1, 1, 31));
        entries.add(LootEntry.item(new ItemStack(Material.PUFFERFISH), 1, 1, 15));
        entries.add(LootEntry.item(new ItemStack(Material.TROPICAL_FISH), 1, 1, 15));
        entries.add(LootEntry.killToken(1, 8, 7.93));
        entries.add(LootEntry.crateKey("bronze", 1, 1, 0.5));
        entries.add(LootEntry.crateKey("silver", 1, 1, 0.1));
        entries.add(LootEntry.crateKey("gold", 1, 1, 0.01));
        addFishableWeapons();
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of(
                "What a catch turns into. Each catch picks ONE entry; a bigger weight is picked more often.",
                "With the weights adding up to 100, each weight is its chance in percent.",
                "type: item (material, or item = saved item bytes) | kill-token | crate-key (crate = crate id)",
                "amount: a number, or a range like 1-8 (picked at random).",
                "Easiest to change in game: /fishLootable (drop any item, crate keys included, onto the screen).",
                "After editing this file by hand, run /fishLootable reload."));
        List<Map<String, Object>> list = new ArrayList<>();
        for (LootEntry entry : entries) list.add(serialize(entry));
        yaml.set("entries", list);
        yaml.set("added-weapons", new ArrayList<>(addedWeapons));
        AsyncFiles.write(plugin, file, yaml.saveToString());
    }

    private static Map<String, Object> serialize(LootEntry entry) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", entry.kind().id());
        map.put("weight", entry.weight());
        switch (entry.kind()) {
            case CRATE_KEY -> map.put("crate", entry.crateId());
            case ITEM -> {
                ItemStack item = entry.item();
                if (item.isSimilar(new ItemStack(item.getType()))) {
                    map.put("material", item.getType().name());
                } else {
                    map.put("item", Base64.getEncoder().encodeToString(item.serializeAsBytes()));
                }
            }
            default -> {
            }
        }
        map.put("amount", entry.min() == entry.max() ? (Object) entry.min() : entry.amountText());
        return map;
    }

    private LootEntry parse(Map<?, ?> map) {
        LootEntry.Kind kind = LootEntry.Kind.parse(text(map.get("type")));
        if (kind == null) return null;

        double weight = number(map.get("weight"), 1.0);
        int[] amount = amount(map.get("amount"));
        switch (kind) {
            case KILL_TOKEN:
                return LootEntry.killToken(amount[0], amount[1], weight);
            case CRATE_KEY: {
                String crate = text(map.get("crate"));
                if (crate == null || crate.isBlank()) return null;
                return LootEntry.crateKey(crate.trim().toLowerCase(Locale.ROOT), amount[0], amount[1], weight);
            }
            default: {
                ItemStack item = null;
                String bytes = text(map.get("item"));
                if (bytes != null && !bytes.isBlank()) {
                    try {
                        item = ItemStack.deserializeBytes(Base64.getDecoder().decode(bytes.trim()));
                    } catch (RuntimeException e) {
                        return null;
                    }
                } else {
                    String name = text(map.get("material"));
                    Material material = name == null ? null : Material.matchMaterial(name.trim());
                    if (material != null && material.isItem() && !material.isAir()) item = new ItemStack(material);
                }
                if (item == null || item.isEmpty()) return null;
                return LootEntry.item(item, amount[0], amount[1], weight);
            }
        }
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static double number(Object value, double fallback) {
        if (value instanceof Number number) return number.doubleValue();
        if (value == null) return fallback;
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int[] amount(Object value) {
        int[] range = parseAmount(value == null ? "1" : String.valueOf(value));
        return range == null ? new int[]{1, 1} : range;
    }

    /** "3" or "1-8" as {min, max}, or null if it is not an amount from 1 to 64. */
    public static int[] parseAmount(String text) {
        if (text == null) return null;
        String cleaned = text.trim().replace(" ", "").replace('–', '-');
        try {
            int dash = cleaned.indexOf('-', 1);
            int min;
            int max;
            if (dash < 0) {
                min = max = Integer.parseInt(cleaned);
            } else {
                min = Integer.parseInt(cleaned.substring(0, dash));
                max = Integer.parseInt(cleaned.substring(dash + 1));
            }
            if (min < 1 || max < min || max > LootEntry.MAX_AMOUNT) return null;
            return new int[]{min, max};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}