package net.rose.customPlugin.events.advent;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.rose.customPlugin.api.registry.WeaponRegistry;
import net.rose.customPlugin.weapon.killtoken.KillToken;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * What each day of the advent calendar gives, one line per day from 1 to 24. A day with no line shows a closed door
 * that says it is empty. Weapon ids are the ones in {@code WeaponCatalog}.
 */
public final class AdventRewards {

    private AdventRewards() {
    }

    public static void register(AdventCalendar advent, KillToken killToken, PeppermintCandy peppermintCandy,
                                WeaponRegistry weaponRegistry) {
        advent.addReward(1, "8 Kill Tokens", () -> killToken.create(8));
        advent.addReward(2, "Peppermint Candy", peppermintCandy::create);
        advent.addReward(3, "Axe Blade", () -> weaponRegistry.create("axeblade"));
        advent.addReward(4, "16 Kill Tokens", () -> killToken.create(16));
        advent.addReward(5, "Peppermint Cutlass", () -> weaponRegistry.create("peppermintcutlass"));
        advent.addReward(6, "Magnetic Disc", () -> weaponRegistry.create("magneticdisc"));
        advent.addReward(7, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(8, "Santa Hat", () -> weaponRegistry.create("santahat"));
        advent.addReward(9, "Tempest Trident", () -> weaponRegistry.create("tempesttrident"));
        advent.addReward(10, "Gingerbread Shield", () -> weaponRegistry.create("gingerbreadshield"));
        advent.addReward(11, "Coal", AdventRewards::coal);
        advent.addReward(12, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(13, "Santa Boots", () -> weaponRegistry.create("santaboots"));
        advent.addReward(14, "Frost Spear", () -> weaponRegistry.create("frostspear"));
        advent.addReward(15, "Krampus Fork", () -> weaponRegistry.create("krampusfork"));
        advent.addReward(16, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(17, "Santa Leggings", () -> weaponRegistry.create("santaleggings"));
        advent.addReward(18, "Soul Totem", () -> weaponRegistry.create("soultotem"));
        advent.addReward(19, "32 Kill Tokens", () -> killToken.create(32));
        advent.addReward(20, "Snow Bow", () -> weaponRegistry.create("snowbow"));
        advent.addReward(21, "Bloodthirst Scythe", () -> weaponRegistry.create("bloodthirstscythe"));
        advent.addReward(22, "48 Kill Tokens", () -> killToken.create(48));
        advent.addReward(23, "Metalic Mace", () -> weaponRegistry.create("metalicmace"));
        // Master's days 24 and 25. Turn them on once season 2 has the weapons (santachestplate, christmastreemace);
        // day 25 also needs AdventCalendar.DAYS = 25 and the day 25 door in AdventMenu.slotOf, or addReward throws.
        // advent.addReward(24, "Santa Chestplate", () -> weaponRegistry.create("santachestplate"));
        // advent.addReward(25, "Christmas Tree Mace", () -> weaponRegistry.create("christmastreemace"));
    }

    private static ItemStack coal() {
        ItemStack coal = new ItemStack(Material.COAL, 1);
        ItemMeta meta = coal.getItemMeta();
        meta.displayName(Component.text("You were naughty this year").decoration(TextDecoration.ITALIC, false));
        coal.setItemMeta(meta);
        return coal;
    }
}
