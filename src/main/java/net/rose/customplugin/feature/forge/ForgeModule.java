package net.rose.customplugin.feature.forge;

import net.rose.customplugin.api.cooldown.CooldownBars;
import net.rose.customplugin.api.enchant.EnchantRegistry;
import net.rose.customplugin.api.enchant.EnchantRoller;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.forge.enchant.Backstab;
import net.rose.customplugin.feature.forge.enchant.Gravity;
import net.rose.customplugin.feature.forge.enchant.Horizon;
import net.rose.customplugin.feature.forge.enchant.Insight;
import net.rose.customplugin.feature.forge.enchant.Limitless;
import net.rose.customplugin.feature.forge.enchant.MinersTouch;
import net.rose.customplugin.feature.forge.enchant.ReducedTime;
import net.rose.customplugin.feature.forge.enchant.Slaughter;
import net.rose.customplugin.feature.forge.enchant.Windburstful;
import net.rose.customplugin.feature.shop.ShopCommandGuard;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Random;

/** Forge enchants and the forge, opened by the Blacksmith NPC. */
public final class ForgeModule implements PluginModule {

    private final Customs customs;
    private EnchantRegistry registry;
    private EnchantStorage storage;
    private Slaughter slaughter;
    private final WeaponRegistry weapons;
    private final CooldownBars cooldowns;
    private ReducedTime reducedTime;
    private Limitless limitless;

    public ForgeModule(Customs customs, WeaponRegistry weapons, CooldownBars cooldowns) {
        this.customs = customs;
        this.weapons = weapons;
        this.cooldowns = cooldowns;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        registry = new EnchantRegistry(plugin);
        storage = new EnchantStorage(plugin, registry);
        // Other plugins can reach the enchant API through Bukkit's services manager.
        plugin.getServer().getServicesManager().register(EnchantRegistry.class, registry, plugin, ServicePriority.Normal);
        plugin.getServer().getServicesManager().register(EnchantStorage.class, storage, plugin, ServicePriority.Normal);
        registerEnchants(plugin);

        EnchantRoller roller = new EnchantRoller(registry, new Random());
        ForgeMenu menu = new ForgeMenu(customs, registry, roller, storage);
        registrar.listen(menu);
        registrar.bind("forge", new ForgeCommand(menu));
        registrar.listen(new ShopCommandGuard(plugin, "forge", "Talk to the Blacksmith to use the forge."));
    }

    /** Add new forge enchants here. */
    private void registerEnchants(JavaPlugin plugin) {
        registry.register(new Windburstful(plugin));
        registry.register(new Backstab());
        registry.register(new Gravity());
        registry.register(new Insight());
        registry.register(new MinersTouch());
        registry.register(new Horizon(customs));
        slaughter = new Slaughter(customs);
        registry.register(slaughter);
        reducedTime = new ReducedTime(weapons);
        registry.register(reducedTime);
        limitless = new Limitless();
        registry.register(limitless);
        cooldowns.setReduction(item -> reducedTime.reductionMs(storage, item));
    }

    /** Only set once the module is enabled, like {@link #storage()}. */
    public EnchantRegistry registry() {
        return registry;
    }

    public EnchantStorage storage() {
        return storage;
    }

    /** This mace's hit cooldown after Limitless and Reduced Time, 0 for none. */
    public long maceCooldownMs(ItemStack mace, long baseMs) {
        if (storage.level(mace, limitless) > 0) return 0;
        return Math.max(0, baseMs - reducedTime.reductionMs(storage, mace));
    }

    /** The extra Kill Tokens a kill with this item gives (Slaughter). */
    public int bonusTokens(ItemStack item) {
        return slaughter.bonusTokens(storage, item);
    }
}
