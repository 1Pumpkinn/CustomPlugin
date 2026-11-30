package net.rose.customPlugin.listener;

import net.rose.customPlugin.api.CustomWeapon;
import net.rose.customPlugin.api.WeaponManager;
import net.rose.customPlugin.api.registry.Legendaries;
import net.rose.customPlugin.api.registry.WeaponRegistry;
import com.google.common.collect.Multimap;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Objects;

/**
 * Lore is stored on the item when it is created, so weapons made before a description changed would keep showing the
 * old one forever. This gives them the current description when their owner joins or picks them up. Only the lore, the
 * unbreakable flag, attribute modifiers (damage, attack speed) and enchantments the weapon no longer gets change: names
 * and everything else stay as they are. Weapons that define an upgrade (see {@code CustomWeapon#upgrade}), like the
 * Turtle Shell armor, are also brought up to date once. The old Verdant armor is swapped for its Turtle Shell piece.
 */
public final class WeaponLoreRefresher implements Listener {

    /** The tag the Verdant armor had (a piece name: helmet, chestplate, leggings or boots). */
    private static final NamespacedKey LEGACY_VERDANT = NamespacedKey.fromString("customplugin:verdant_armor");

    private final WeaponRegistry registry;
    private final Legendaries legendaries;
    private final WeaponManager weapons;

    public WeaponLoreRefresher(WeaponRegistry registry, Legendaries legendaries, WeaponManager weapons) {
        this.registry = registry;
        this.legendaries = legendaries;
        this.weapons = weapons;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        PlayerInventory inventory = event.getPlayer().getInventory();
        int size = inventory.getContents().length;
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = inventory.getItem(slot);
            ItemStack converted = fromVerdant(stack);
            if (converted != null) {
                inventory.setItem(slot, converted);
            } else if (refresh(stack)) {
                inventory.setItem(slot, stack);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Item item = event.getItem();
        ItemStack stack = item.getItemStack();
        ItemStack converted = fromVerdant(stack);
        if (converted != null) {
            item.setItemStack(converted);
        } else if (refresh(stack)) {
            item.setItemStack(stack);
        }
    }

    /** A piece of the old Verdant armor becomes the matching Turtle Shell piece (null if the stack is not one). */
    private ItemStack fromVerdant(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta() || LEGACY_VERDANT == null) return null;
        String piece = stack.getItemMeta().getPersistentDataContainer().get(LEGACY_VERDANT, PersistentDataType.STRING);
        return piece == null ? null : registry.create("turtle" + piece);
    }

    /** Returns true if the stack's lore, unbreakable flag or skipped enchantments were changed. */
    private boolean refresh(ItemStack stack) {
        Legendaries.Weapon weapon = legendaries.identify(stack);
        if (weapon == null) return false;

        ItemStack fresh = registry.create(weapon.id());
        if (fresh == null) return false;

        boolean changed = false;

        List<Component> lore = fresh.lore();
        if (!Objects.equals(stack.lore(), lore)) {
            stack.lore(lore);
            changed = true;
        }

        // Weapons made before they became unbreakable get that too.
        ItemMeta meta = stack.getItemMeta();
        boolean metaChanged = false;
        if (!meta.isUnbreakable()) {
            meta.setUnbreakable(true);
            metaChanged = true;
        }

        // Weapons made before their damage or attack speed changed get the current ones (only when the weapon sets any).
        Multimap<Attribute, AttributeModifier> freshModifiers = fresh.getItemMeta().getAttributeModifiers();
        if (freshModifiers != null && !freshModifiers.isEmpty()
                && !Objects.equals(meta.getAttributeModifiers(), freshModifiers)) {
            meta.setAttributeModifiers(freshModifiers);
            metaChanged = true;
        }

        if (metaChanged) {
            stack.setItemMeta(meta);
            changed = true;
        }

        // Enchantments a weapon no longer gets (e.g. fire aspect on the mace) are quietly taken off old copies.
        CustomWeapon definition = weapons.byId(weapon.id());
        if (definition != null && definition.stripSkippedEnchants(stack)) changed = true;
        if (definition != null && definition.upgrade(stack)) changed = true;
        return changed;
    }
}
