package net.rose.customplugin.feature.forge.enchant;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

/** Common, any armor piece: less knockback. Pieces add up. */
public final class Gravity extends CustomEnchant {

    /** Knockback removed per piece at levels I, II and III. */
    private static final double[] REDUCTION = {0.02, 0.03, 0.05};

    public Gravity() {
        super("gravity", "Gravity", EnchantRarity.COMMON, REDUCTION.length, EnchantTarget.ARMOR);
    }

    @Override
    public Listener createListener(JavaPlugin plugin) {
        EnchantStorage storage = Objects.requireNonNull(
                plugin.getServer().getServicesManager().load(EnchantStorage.class));

        return new Listener() {
            @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
            public void onKnockback(EntityKnockbackEvent event) {
                // players and test dummies (and any mob wearing it)
                if (!(event.getEntity() instanceof LivingEntity living)) return;
                EntityEquipment equipment = living.getEquipment();
                if (equipment == null) return;

                double reduction = 0;
                for (ItemStack piece : equipment.getArmorContents()) {
                    int level = storage.level(piece, Gravity.this);
                    if (level > 0) reduction += REDUCTION[level - 1];
                }
                if (reduction > 0) event.setKnockback(event.getKnockback().multiply(1 - reduction));
            }
        };
    }
}
