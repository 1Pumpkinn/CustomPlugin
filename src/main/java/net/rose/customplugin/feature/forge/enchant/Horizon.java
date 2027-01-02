package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantRegistry;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import net.rose.customplugin.api.registry.Customs;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Common, thrown discs: the disc flies one block farther per level before turning back. */
public final class Horizon extends CustomEnchant {

    private static final String ID = "horizon";

    private final Customs customs;

    public Horizon(Customs customs) {
        super(ID, "Horizon", EnchantRarity.COMMON, 3, EnchantTarget.DISC);
        this.customs = customs;
    }

    /** Only the custom discs; plain music discs can't be thrown. */
    @Override
    public boolean canEnchant(ItemStack item) {
        return super.canEnchant(item) && customs.identify(item) != null;
    }

    /** Extra outbound range of a thrown item, in blocks. */
    public static double extraRange(JavaPlugin plugin, ItemStack item) {
        EnchantRegistry registry = plugin.getServer().getServicesManager().load(EnchantRegistry.class);
        EnchantStorage storage = plugin.getServer().getServicesManager().load(EnchantStorage.class);
        if (registry == null || storage == null) return 0;
        CustomEnchant horizon = registry.byId(ID);
        return horizon == null ? 0 : storage.level(item, horizon);
    }
}
