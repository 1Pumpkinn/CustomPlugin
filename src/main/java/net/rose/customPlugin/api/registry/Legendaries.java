package net.rose.customPlugin.api.registry;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every custom weapon in the plugin (added by {@code WeaponManager.register}), so something can ask which of them a player is carrying. */
public final class Legendaries {

    /** A custom weapon: {@code id} is its /weapon name (also the key in config.yml), {@code color} its signature color. */
    public record WeaponInfo(String id, String name, TextColor color) {
    }

    private record Entry(NamespacedKey key, WeaponInfo weapon) {
    }

    private final List<Entry> entries;
    /** Tags (a LONG on the item) that mark a weapon standing in for another one, and the id of the weapon it counts as. */
    private final Map<NamespacedKey, String> standIns = new LinkedHashMap<>();

    public Legendaries() {
        this.entries = new ArrayList<>();
    }

    /** Adds a weapon (done for you by WeaponManager.register). Every weapon added here counts for the weapon limit, death notice and dropped-item beacon. */
    public void register(NamespacedKey key, String id, String name, TextColor color) {
        entries.add(new Entry(key, new WeaponInfo(id, name, color)));
    }

    /** Colored names of the distinct custom weapons anywhere in the player's inventory, armor and offhand included. */
    public List<Component> carriedBy(Player player) {
        List<Component> found = new ArrayList<>();
        for (Entry entry : entries) {
            for (ItemStack stack : player.getInventory().getContents()) {
                if (has(stack, entry.key())) {
                    found.add(Component.text(entry.weapon().name(), entry.weapon().color()));
                    break;
                }
            }
        }
        return found;
    }

    /**
     * Items carrying this tag are a weapon standing in for another (the Mimic Wand turned into someone else's weapon).
     * {@link #identifyCounted} counts them as the weapon with this id, so the weapon limit charges them as that weapon.
     */
    public void registerStandIn(NamespacedKey marker, String countsAsId) {
        standIns.put(marker, countsAsId);
    }

    /** The registered weapon with this id, or null. */
    public WeaponInfo byId(String id) {
        for (Entry entry : entries) {
            if (entry.weapon().id().equals(id)) return entry.weapon();
        }
        return null;
    }

    /**
     * Like {@link #identify}, but a stand-in (see {@link #registerStandIn}) is the weapon it counts as, not the one it
     * looks like. This is what the weapon limit counts; everything that reads or rewrites the item itself (lore,
     * model, enchantments) keeps using {@link #identify}.
     */
    public WeaponInfo identifyCounted(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return null;
        if (!standIns.isEmpty()) {
            PersistentDataContainer data = stack.getItemMeta().getPersistentDataContainer();
            for (Map.Entry<NamespacedKey, String> standIn : standIns.entrySet()) {
                if (!data.has(standIn.getKey(), PersistentDataType.LONG)) continue;
                WeaponInfo counted = byId(standIn.getValue());
                if (counted != null) return counted;
            }
        }
        return identify(stack);
    }

    /** Which custom weapon this stack is, or null if it is not one. */
    public WeaponInfo identify(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return null;
        for (Entry entry : entries) {
            if (has(stack, entry.key())) return entry.weapon();
        }
        return null;
    }

    private static boolean has(ItemStack stack, NamespacedKey key) {
        if (stack == null || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }
}
