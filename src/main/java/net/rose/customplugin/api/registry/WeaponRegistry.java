package net.rose.customplugin.api.registry;

import net.rose.customplugin.api.weapon.CustomWeapon;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Weapons by command name. */
public final class WeaponRegistry {

    private final Map<String, CustomWeapon> weapons = new LinkedHashMap<>();
    /** By base item, for fast lookup. */
    private final Map<Material, List<CustomWeapon>> byMaterial = new EnumMap<>(Material.class);

    public void register(CustomWeapon weapon) {
        weapons.put(weapon.id().toLowerCase(Locale.ROOT), weapon);
        List<CustomWeapon> bucket = byMaterial.get(weapon.baseMaterial());
        if (bucket == null) {
            bucket = new ArrayList<>();
            byMaterial.put(weapon.baseMaterial(), bucket);
        }
        bucket.add(weapon);
    }

    /** Names in registration order. */
    public Set<String> ids() {
        return Collections.unmodifiableSet(weapons.keySet());
    }

    public boolean has(String id) {
        return weapons.containsKey(id.toLowerCase(Locale.ROOT));
    }

    /** New copy, or null. */
    @Nullable
    public ItemStack create(String id) {
        CustomWeapon weapon = weapons.get(id.toLowerCase(Locale.ROOT));
        return weapon == null ? null : weapon.create();
    }

    /** New copy; throws if unknown. */
    @NotNull
    public ItemStack createOrThrow(String id) {
        CustomWeapon weapon = weapons.get(id.toLowerCase(Locale.ROOT));
        if (weapon == null) throw new IllegalArgumentException("No weapon named '" + id + "'");
        return weapon.create();
    }

    /** Weapon for this stack, or null. */
    @Nullable
    public CustomWeapon weaponOf(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        List<CustomWeapon> candidates = byMaterial.get(stack.getType());
        if (candidates == null) return null;
        for (CustomWeapon weapon : candidates) {
            if (weapon.isWeapon(stack)) return weapon;
        }
        return null;
    }
}
