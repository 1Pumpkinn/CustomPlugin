package net.rose.customplugin.api.enchant;

import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All forge enchants, by id. */
public final class EnchantRegistry {

    private final JavaPlugin plugin;
    private final Map<String, CustomEnchant> enchants = new LinkedHashMap<>();

    public EnchantRegistry(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Adds the enchant and registers its listener. Throws if the id is taken. */
    public void register(CustomEnchant enchant) {
        if (enchants.putIfAbsent(enchant.id(), enchant) != null) {
            throw new IllegalArgumentException("Enchant already registered: " + enchant.id());
        }
        Listener listener = enchant.createListener(plugin);
        if (listener != null) plugin.getServer().getPluginManager().registerEvents(listener, plugin);
    }

    @Nullable
    public CustomEnchant byId(String id) {
        return enchants.get(id);
    }

    /** In registration order. */
    public Collection<CustomEnchant> all() {
        return Collections.unmodifiableCollection(enchants.values());
    }

    /** Every enchant that can be rolled for this item. */
    public List<CustomEnchant> applicableTo(ItemStack item) {
        return enchants.values().stream().filter(enchant -> enchant.canEnchant(item)).toList();
    }
}
