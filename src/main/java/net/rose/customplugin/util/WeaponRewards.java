package net.rose.customplugin.util;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.rose.customplugin.api.weapon.CustomWeapon;
import net.rose.customplugin.api.ShopCategory;
import net.rose.customplugin.api.weapon.WeaponManager;
import net.rose.customplugin.api.registry.DisabledWeapons;
import net.rose.customplugin.api.registry.WeaponRegistry;
import net.rose.customplugin.feature.limit.WeaponLimit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * Picks the weapons that events and contracts hand out: "a random tier 2 weapon" and so on. Tiers are the ones in
 * weapons.yml ({@code weapons.<id>.tier}), so a weapon that is moved to another tier is rewarded from that tier at once.
 * Armor pieces are never picked, and neither are limited weapons (see {@link CustomWeapon#isLimited()}).
 */
public final class WeaponRewards {

    private final WeaponManager weapons;
    private final WeaponRegistry registry;
    private final WeaponLimit limit;
    private final DisabledWeapons disabled;

    public WeaponRewards(WeaponManager weapons, WeaponRegistry registry, WeaponLimit limit, DisabledWeapons disabled) {
        this.disabled = disabled;
        this.weapons = weapons;
        this.registry = registry;
        this.limit = limit;
    }

    /** The ids of every rewardable weapon in the tier. */
    public List<String> idsOfTier(int tier) {
        List<String> ids = new ArrayList<>();
        for (CustomWeapon weapon : weapons.all()) {
            if (weapon.shopCategory() != ShopCategory.WEAPON || weapon.isLimited() || disabled.isDisabled(weapon.id())) continue;
            if (limit.settings().tier(weapon.id()) == tier) ids.add(weapon.id());
        }
        return ids;
    }

    /**
     * A fresh copy of a random weapon of the tier, or null if there is none. When {@code owner} can't carry two of the
     * same weapon, the ones they already have are left out (unless that would leave nothing).
     */
    public ItemStack randomWeapon(int tier, Player owner) {
        List<String> ids = idsOfTier(tier);
        if (ids.isEmpty()) return null;

        if (owner != null && limit.blocksDuplicates(owner)) {
            Set<String> carried = limit.summarize(owner).weapons().stream()
                    .map(entry -> entry.weapon().id())
                    .collect(Collectors.toSet());
            List<String> fresh = new ArrayList<>(ids);
            fresh.removeAll(carried);
            if (!fresh.isEmpty()) ids = fresh;
        }
        String id = ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
        return registry.create(id);
    }

    /**
     * {@code count} fresh weapons of the tier. They are all different while the tier has enough weapons; past that the
     * tier is shuffled again and used up once more. Empty if the tier has no weapons.
     */
    public List<ItemStack> randomWeapons(int tier, int count) {
        List<String> ids = new ArrayList<>(idsOfTier(tier));
        List<ItemStack> picked = new ArrayList<>();
        if (ids.isEmpty()) return picked;

        Collections.shuffle(ids);
        for (int i = 0; i < count; i++) {
            if (i > 0 && i % ids.size() == 0) Collections.shuffle(ids);
            ItemStack weapon = registry.create(ids.get(i % ids.size()));
            if (weapon != null) picked.add(weapon);
        }
        return picked;
    }

    /** A fresh copy of the weapon by id, or null if no weapon has that id or it can't be a reward. */
    public ItemStack weapon(String id) {
        if (disabled.isDisabled(id)) return null; // switched off with /customweapon disable
        CustomWeapon weapon = weapons.byId(id);
        if (weapon != null && !weapon.allowsNamedRewards()) return null;
        return registry.create(id);
    }

    /** The weapon's display name, or the id if it is not a known weapon. */
    public String nameOf(String id) {
        CustomWeapon weapon = weapons.byId(id);
        return weapon == null ? id : weapon.displayName();
    }

    /** The weapon's color, or white if it is not a known weapon. */
    public TextColor colorOf(String id) {
        CustomWeapon weapon = weapons.byId(id);
        return weapon == null ? NamedTextColor.WHITE : weapon.color();
    }

    /**
     * Puts the items in the player's inventory and drops whatever does not fit at their feet, so a reward is never lost.
     */
    public static void give(Player player, List<ItemStack> items) {
        Location at = player.getLocation();
        for (ItemStack item : items) {
            if (item == null || item.isEmpty()) continue;
            for (ItemStack left : player.getInventory().addItem(item).values()) {
                player.getWorld().dropItem(at, left);
            }
        }
    }

    /**
     * Gives the item to the player: inventory first, then a free slot of the 2x2 crafting grid (when they have no other
     * menu open), and only then the floor at their feet, so a reward is never lost.
     */
    public static void giveOrCraftingGrid(Player player, ItemStack item) {
        if (item == null || item.isEmpty()) return;
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        if (left.isEmpty()) return;

        ItemStack rest = left.values().iterator().next();
        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getType() == InventoryType.CRAFTING) {
            // Slot 0 is the result, 1 to 4 are the grid.
            for (int slot = 1; slot <= 4 && rest != null; slot++) {
                ItemStack there = top.getItem(slot);
                if (there == null || there.isEmpty()) {
                    top.setItem(slot, rest);
                    rest = null;
                }
            }
        }
        if (rest != null) player.getWorld().dropItem(player.getLocation(), rest);
        player.updateInventory();
    }
}
