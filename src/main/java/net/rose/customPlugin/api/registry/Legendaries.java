package net.rose.customPlugin.api.registry;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Every custom weapon in the plugin (added by {@code WeaponManager.register}), so something can ask which of them a player is carrying. */
public final class Legendaries {

    /** A custom weapon: {@code id} is its /weapon name (also the key in config.yml), {@code color} its signature color. */
    public record WeaponInfo(String id, String name, TextColor color) {
    }

    /** Every weapon by its item tag, in registration order; a LinkedHashMap so {@link #carriedBy} keeps the /weapon order. */
    private final Map<NamespacedKey, WeaponInfo> entries = new LinkedHashMap<>();
    /** The same weapons by their id, so id lookups do not scan. */
    private final Map<String, WeaponInfo> byId = new HashMap<>();
    /** Tags (a LONG on the item) that mark a weapon standing in for another one, and the id of the weapon it counts as. */
    private final Map<NamespacedKey, String> standIns = new LinkedHashMap<>();
    /** Tags (a STRING on the item) that hold the id of the weapon the item is covering, see {@link #registerCoverTag}. */
    private final Set<NamespacedKey> coverTags = new LinkedHashSet<>();

    /** Adds a weapon (done for you by WeaponManager.register). Every weapon added here counts for the weapon limit, death notice and dropped-item beacon. */
    public void register(NamespacedKey key, String id, String name, TextColor color) {
        WeaponInfo info = new WeaponInfo(id, name, color);
        entries.put(key, info);
        byId.put(id, info);
    }

    /** Colored names of the distinct custom weapons anywhere in the player's inventory, armor and offhand included. Weapons hidden under a placeholder (see {@link #registerCoverTag}) are carried too. */
    public List<Component> carriedBy(Player player) {
        // getItemMeta() copies the meta, so read each slot's data container once instead of once per weapon.
        List<PersistentDataContainer> carried = new ArrayList<>();
        Set<String> covered = new HashSet<>();
        for (ItemStack stack : player.getInventory().getContents()) {
            PersistentDataContainer data = dataOf(stack);
            if (data == null) continue;
            carried.add(data);
            for (NamespacedKey tag : coverTags) {
                String id = data.get(tag, PersistentDataType.STRING);
                if (id != null) covered.add(id);
            }
        }
        List<Component> found = new ArrayList<>();
        for (Map.Entry<NamespacedKey, WeaponInfo> entry : entries.entrySet()) {
            if (covered.contains(entry.getValue().id())) {
                found.add(Component.text(entry.getValue().name(), entry.getValue().color()));
                continue;
            }
            for (PersistentDataContainer data : carried) {
                if (data.has(entry.getKey(), PersistentDataType.BYTE)) {
                    found.add(Component.text(entry.getValue().name(), entry.getValue().color()));
                    break;
                }
            }
        }
        return found;
    }

    /**
     * An item with this tag (a STRING holding a weapon id) is a placeholder covering that weapon, such as the one the
     * Bonegrinder puts in the offhand while the real offhand item is hidden. {@link #identifyCounted} counts it as the
     * weapon it covers, so the weapon limit keeps charging for a hidden weapon. Everything that reads the item itself
     * ({@link #identify}: lore, model, enchantments) ignores it.
     */
    public void registerCoverTag(NamespacedKey tag) {
        coverTags.add(tag);
    }

    /**
     * Items carrying this tag are a weapon standing in for another (the Mimic Wand turned into someone else's weapon).
     * {@link #identifyCounted} counts them as the weapon with this id, so the weapon limit charges them as that weapon.
     */
    public void registerStandIn(NamespacedKey marker, String countsAsId) {
        standIns.put(marker, countsAsId);
    }

    /** The registered weapon with this id, or null. */
    @Nullable
    public WeaponInfo byId(String id) {
        return byId.get(id);
    }

    /**
     * Like {@link #identify}, but a stand-in (see {@link #registerStandIn}) is the weapon it counts as, not the one it
     * looks like. This is what the weapon limit counts; everything that reads or rewrites the item itself (lore,
     * model, enchantments) keeps using {@link #identify}.
     */
    @Nullable
    public WeaponInfo identifyCounted(@Nullable ItemStack stack) {
        PersistentDataContainer data = dataOf(stack);
        if (data == null) return null;
        for (Map.Entry<NamespacedKey, String> standIn : standIns.entrySet()) {
            if (!data.has(standIn.getKey(), PersistentDataType.LONG)) continue;
            WeaponInfo counted = byId(standIn.getValue());
            if (counted != null) return counted;
        }
        for (NamespacedKey tag : coverTags) {
            String id = data.get(tag, PersistentDataType.STRING);
            WeaponInfo covered = id == null ? null : byId(id);
            if (covered != null) return covered;
        }
        return identify(data);
    }

    /** Which custom weapon this stack is, or null if it is not one. */
    @Nullable
    public WeaponInfo identify(@Nullable ItemStack stack) {
        return identify(dataOf(stack));
    }

    private @Nullable WeaponInfo identify(@Nullable PersistentDataContainer data) {
        if (data == null) return null;
        for (Map.Entry<NamespacedKey, WeaponInfo> entry : entries.entrySet()) {
            if (data.has(entry.getKey(), PersistentDataType.BYTE)) return entry.getValue();
        }
        return null;
    }

    /** The stack's persistent data, or null if it has none. Copies the meta once; callers reuse the result. */
    private static @Nullable PersistentDataContainer dataOf(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer();
    }
}
