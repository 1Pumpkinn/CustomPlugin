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

/** Picks reward weapons by tier, excluding armor and limited weapons. */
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

    /** Rewardable ids in a tier. */
    public List<String> idsOfTier(int tier) {
        List<String> ids = new ArrayList<>();
        for (CustomWeapon weapon : weapons.all()) {
            if (weapon.shopCategory() != ShopCategory.WEAPON || weapon.isLimited() || disabled.isDisabled(weapon.id())) continue;
            if (limit.settings().tier(weapon.id()) == tier) ids.add(weapon.id());
        }
        return ids;
    }

    /** Random weapon, avoiding ones the owner has if duplicates aren't allowed. Null if none. */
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

    /** Random weapon for an event prize. Null if none. */
    public ItemStack randomEventWeapon(int tier) {
        List<String> ids = eventIdsOfTier(tier);
        if (ids.isEmpty()) return null;
        return registry.create(ids.get(ThreadLocalRandom.current().nextInt(ids.size())));
    }

    /** {@code count} weapons for event loot, distinct until the tier runs out. */
    public List<ItemStack> randomEventWeapons(int tier, int count) {
        List<String> ids = eventIdsOfTier(tier);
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

    /** Weapon by id, or null if not rewardable. */
    public ItemStack weapon(String id) {
        if (disabled.isDisabled(id)) return null; // disabled
        CustomWeapon weapon = weapons.byId(id);
        if (weapon != null && !weapon.allowsNamedRewards()) return null;
        return registry.create(id);
    }

    /** Weapon by id for event loot, or null if events may not give it. */
    public ItemStack eventWeapon(String id) {
        CustomWeapon weapon = weapons.byId(id);
        if (weapon != null && !weapon.allowsEventDrops()) return null;
        return weapon(id);
    }

    /** Rewardable ids in a tier that events may give. */
    private List<String> eventIdsOfTier(int tier) {
        List<String> ids = new ArrayList<>(idsOfTier(tier));
        ids.removeIf(id -> !weapons.byId(id).allowsEventDrops());
        return ids;
    }

    /** Display name or id. */
    public String nameOf(String id) {
        CustomWeapon weapon = weapons.byId(id);
        return weapon == null ? id : weapon.displayName();
    }

    /** Color or white. */
    public TextColor colorOf(String id) {
        CustomWeapon weapon = weapons.byId(id);
        return weapon == null ? NamedTextColor.WHITE : weapon.color();
    }

    /** Gives items, dropping overflow. */
    public static void give(Player player, List<ItemStack> items) {
        Location at = player.getLocation();
        for (ItemStack item : items) {
            if (item == null || item.isEmpty()) continue;
            for (ItemStack left : player.getInventory().addItem(item).values()) {
                player.getWorld().dropItem(at, left);
            }
        }
    }

    /** Inventory, then crafting grid, then floor. */
    public static void giveOrCraftingGrid(Player player, ItemStack item) {
        if (item == null || item.isEmpty()) return;
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        if (left.isEmpty()) return;

        ItemStack rest = left.values().iterator().next();
        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getType() == InventoryType.CRAFTING) {
            // slots 1-4 are the grid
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
