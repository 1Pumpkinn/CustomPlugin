package net.rose.customplugin.feature.forge.enchant;

import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Who hit, and with what, for melee and projectile hits. */
final class Hits {

    private Hits() {
    }

    @Nullable
    static Player attacker(Entity direct) {
        if (direct instanceof Player player) return player;
        if (direct instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    /** The thrown trident, the bow or crossbow that fired, or else what is in the attacker's main hand. */
    @Nullable
    static ItemStack weapon(Entity direct) {
        if (direct instanceof Trident trident) return trident.getItemStack();
        if (direct instanceof AbstractArrow arrow) return arrow.getWeapon();
        Player player = attacker(direct);
        return player == null ? null : player.getInventory().getItemInMainHand();
    }
}
