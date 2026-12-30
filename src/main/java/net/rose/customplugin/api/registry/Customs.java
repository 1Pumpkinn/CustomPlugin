package net.rose.customplugin.api.registry;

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

/** All custom weapons, for checking what players carry. */
public final class Customs {

    /** {@code id} is the /weapon name and weapons.yml key. */
    public record WeaponInfo(String id, String name, TextColor color) {
    }

    /** By item tag, in registration order. */
    private final Map<NamespacedKey, WeaponInfo> entries = new LinkedHashMap<>();
    /** By id. */
    private final Map<String, WeaponInfo> byId = new HashMap<>();
    /** Stand-in tags (LONG) -> counted weapon id. */
    private final Map<NamespacedKey, String> standIns = new LinkedHashMap<>();
    /** Cover tags (STRING weapon id). */
    private final Set<NamespacedKey> coverTags = new LinkedHashSet<>();

    /** Registers a weapon. */
    public void register(NamespacedKey key, String id, String name, TextColor color) {
        WeaponInfo info = new WeaponInfo(id, name, color);
        entries.put(key, info);
        byId.put(id, info);
    }

    /** Distinct weapons carried, including covered ones. */
    public List<Component> carriedBy(Player player) {
        // read each item's meta once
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
     * Tag for placeholders covering a weapon. Only {@link #identifyCounted} sees it, so the weapon limit still counts
     * hidden weapons.
     */
    public void registerCoverTag(NamespacedKey tag) {
        coverTags.add(tag);
    }

    /** Tag for items standing in as another weapon (Mimic Wand), counted as that id. */
    public void registerStandIn(NamespacedKey marker, String countsAsId) {
        standIns.put(marker, countsAsId);
    }

    /** Weapon by id, or null. */
    @Nullable
    public WeaponInfo byId(String id) {
        return byId.get(id);
    }

    /** Like {@link #identify}, but counts stand-ins and covers. Used by the weapon limit. */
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

    /** The weapon this stack is, or null. */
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

    /** Persistent data or null. */
    private static @Nullable PersistentDataContainer dataOf(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer();
    }
}
