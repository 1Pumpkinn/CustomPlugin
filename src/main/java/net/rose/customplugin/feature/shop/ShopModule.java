package net.rose.customplugin.feature.shop;

import net.rose.customplugin.api.ShopCategory;
import net.rose.customplugin.api.registry.DisabledWeapons;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.feature.limit.WeaponLimit;
import net.rose.customplugin.module.ModuleRegistrar;
import net.rose.customplugin.module.PluginModule;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.plugin.java.JavaPlugin;

/** The weapon shop and the armor shop, each opened by its own NPC. */
public final class ShopModule implements PluginModule {

    private final WeaponManager weaponManager;
    private final WeaponRegistry weaponRegistry;
    private final WeaponLimit weaponLimit;
    private final DisabledWeapons disabledWeapons;
    private final KillToken killToken;
    private ShopMenu weaponShop;

    public ShopModule(WeaponManager weaponManager, WeaponRegistry weaponRegistry, WeaponLimit weaponLimit,
                      DisabledWeapons disabledWeapons, KillToken killToken) {
        this.weaponManager = weaponManager;
        this.weaponRegistry = weaponRegistry;
        this.weaponLimit = weaponLimit;
        this.disabledWeapons = disabledWeapons;
        this.killToken = killToken;
    }

    @Override
    public void enable(ModuleRegistrar registrar) {
        JavaPlugin plugin = registrar.plugin();
        weaponShop = new ShopMenu(plugin, weaponRegistry, weaponLimit, killToken, "Weapon Shop", "weapon",
                this::sellsWeapon);
        registrar.listen(weaponShop);
        registrar.bind("shop", new ShopCommand(weaponShop));
        registrar.listen(new ShopkeeperShopListener(plugin, weaponShop, "shopkeepers.open-shop-names"));
        registrar.listen(new ShopCommandGuard(plugin, "shop", "Use the shop NPC to open the shop."));

        // The armor shop: the same menu, for armor only. Opened by its own NPC, never typed.
        ShopMenu armorShop = new ShopMenu(plugin, weaponRegistry, weaponLimit, killToken, "Armor Shop", "armor piece",
                id -> sells(ShopCategory.ARMOR, id));
        registrar.listen(armorShop);
        registrar.bind("armorshop", new ShopCommand(armorShop));
        registrar.listen(new ShopkeeperShopListener(plugin, armorShop, "shopkeepers.open-armor-shop-names"));
        registrar.listen(new ShopCommandGuard(plugin, "armorshop", "Use the Armor Shop NPC to open the armor shop."));
    }

    /** The weapon shop's menu, which prestige adds discounts to. Only set once the module is enabled. */
    public ShopMenu weaponShop() {
        return weaponShop;
    }

    /** Whether the weapon shop lists the id. */
    public boolean sellsWeapon(String id) {
        return sells(ShopCategory.WEAPON, id);
    }

    /**
     * Whether the shop of this category lists the id: it belongs there, is sold (seasonal weapons such as the Peppermint
     * Cutlass are not) and isn't disabled with /customweapon disable. Unknown ids count as weapons.
     */
    private boolean sells(ShopCategory category, String id) {
        CustomWeapon weapon = weaponManager.byId(id);
        ShopCategory actual = weapon == null ? ShopCategory.WEAPON : weapon.shopCategory();
        return actual == category && (weapon == null || weapon.isSoldInShop()) && !disabledWeapons.isDisabled(id);
    }
}
