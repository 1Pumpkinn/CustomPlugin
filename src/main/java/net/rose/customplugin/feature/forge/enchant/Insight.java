package net.rose.customplugin.feature.forge.enchant;

import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

/**
 * Rare, any armor piece: XP orbs give 3x while it is worn. More pieces don't add up. Orbs dropped by a dead player
 * don't count, or players could multiply their XP by killing each other.
 */
public final class Insight extends CustomEnchant {

    private static final int MULTIPLIER = 3;

    public Insight() {
        super("insight", "Insight", EnchantRarity.RARE, 1, EnchantTarget.ARMOR);
    }

    @Override
    public Listener createListener(JavaPlugin plugin) {
        EnchantStorage storage = Objects.requireNonNull(
                plugin.getServer().getServicesManager().load(EnchantStorage.class));

        return new Listener() {
            // changes what the player gains, not the orb: a merged orb is picked up many times and would compound
            @EventHandler(priority = EventPriority.HIGH)
            public void onExpChange(PlayerExpChangeEvent event) {
                if (!(event.getSource() instanceof ExperienceOrb orb) || event.getAmount() <= 0) return;
                if (orb.getSpawnReason() == ExperienceOrb.SpawnReason.PLAYER_DEATH) return;
                for (ItemStack piece : event.getPlayer().getInventory().getArmorContents()) {
                    if (storage.level(piece, Insight.this) > 0) {
                        event.setAmount(event.getAmount() * MULTIPLIER);
                        return;
                    }
                }
            }
        };
    }
}
