package net.rose.customplugin.feature.forge.enchant;

import net.minecraft.core.HolderSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SimpleExplosionDamageCalculator;
import net.minecraft.world.level.block.Block;
import net.rose.customplugin.api.enchant.CustomEnchant;
import net.rose.customplugin.api.enchant.EnchantRarity;
import net.rose.customplugin.api.enchant.EnchantStorage;
import net.rose.customplugin.api.enchant.EnchantTarget;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;
import java.util.Optional;

/**
 * Common, any weapon: Wind Burst I to III under its own name. The vanilla enchant is never put on the item; the
 * burst is done here with the values from vanilla's {@code data/minecraft/enchantment/wind_burst.json} (26.2).
 */
public final class Windburstful extends CustomEnchant {

    /** Knockback multiplier for levels I, II and III. */
    private static final float[] KNOCKBACK = {1.2f, 1.75f, 2.2f};
    private static final float RADIUS = 3.5f;
    /** Blocks the attacker must have fallen for the burst to happen. */
    private static final float MIN_FALL_DISTANCE = 1.5f;

    /** Set only on items forged by the old version, which added the real enchant: their level before that. */
    private final NamespacedKey previousKey;

    public Windburstful(JavaPlugin plugin) {
        super("windburstful", "Windburstful", EnchantRarity.COMMON, KNOCKBACK.length,
                EnchantTarget.SWORD, EnchantTarget.AXE, EnchantTarget.SPEAR, EnchantTarget.MACE,
                EnchantTarget.TRIDENT, EnchantTarget.BOW, EnchantTarget.CROSSBOW);
        this.previousKey = new NamespacedKey(plugin, "windburstful_previous");
    }

    /** Not for weapons that have real Wind Burst already, which would burst twice. */
    @Override
    public boolean canEnchant(ItemStack item) {
        if (!super.canEnchant(item)) return false;
        Integer previous = item.hasItemMeta()
                ? item.getItemMeta().getPersistentDataContainer().get(previousKey, PersistentDataType.INTEGER)
                : null;
        int real = previous != null ? previous : item.getEnchantmentLevel(Enchantment.WIND_BURST);
        return real == 0;
    }

    /** Takes the real Wind Burst added by the old version back off. Does nothing to other items. */
    @Override
    public void onRemove(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return;
        Integer previous = item.getItemMeta().getPersistentDataContainer()
                .get(previousKey, PersistentDataType.INTEGER);
        if (previous == null) return;

        item.editMeta(meta -> meta.getPersistentDataContainer().remove(previousKey));
        if (previous > 0) item.addUnsafeEnchantment(Enchantment.WIND_BURST, previous);
        else item.removeEnchantment(Enchantment.WIND_BURST);
    }

    @Override
    public Listener createListener(JavaPlugin plugin) {
        EnchantStorage storage = Objects.requireNonNull(
                plugin.getServer().getServicesManager().load(EnchantStorage.class));

        return new Listener() {
            @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
            public void onHit(EntityDamageByEntityEvent event) {
                if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
                if (!(event.getDamager() instanceof Player player)) return;
                if (!(event.getEntity() instanceof LivingEntity)) return;

                ItemStack weapon = player.getInventory().getItemInMainHand();
                int level = storage.level(weapon, Windburstful.this);
                if (level == 0 || weapon.getEnchantmentLevel(Enchantment.WIND_BURST) > 0) return;

                // vanilla's conditions: falling at least 1.5 blocks, not flying or gliding
                if (player.getFallDistance() < MIN_FALL_DISTANCE || player.isFlying() || player.isGliding()) return;

                // a tick later, so a mace smash stopping the attacker's fall can't cancel the launch
                // like vanilla, burst where the attacker is when it goes off: an older position would be behind a
                // moving player and push them forward
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (player.isOnline() && !player.isDead()) burst(player.getLocation(), level);
                });
            }

            @EventHandler
            public void onJoin(PlayerJoinEvent event) {
                cleanUp(event.getPlayer().getInventory());
            }

            @EventHandler
            public void onClose(InventoryCloseEvent event) {
                cleanUp(event.getPlayer().getInventory());
            }
        };
    }

    private void cleanUp(Inventory inventory) {
        for (ItemStack item : inventory.getContents()) onRemove(item);
    }

    /** The explosion of vanilla Wind Burst: knockback only, no damage or fire, and it triggers blocks. */
    private static void burst(Location at, int level) {
        ServerLevel world = ((CraftWorld) at.getWorld()).getHandle();
        Optional<HolderSet<Block>> immune = BuiltInRegistries.BLOCK
                .get(BlockTags.BLOCKS_WIND_CHARGE_EXPLOSIONS)
                .map(blocks -> (HolderSet<Block>) blocks);

        world.explode(null, null,
                new SimpleExplosionDamageCalculator(true, false, Optional.of(KNOCKBACK[level - 1]), immune),
                at.getX(), at.getY(), at.getZ(), RADIUS, false, Level.ExplosionInteraction.TRIGGER,
                ParticleTypes.GUST_EMITTER_SMALL, ParticleTypes.GUST_EMITTER_LARGE,
                WeightedList.of(), SoundEvents.WIND_CHARGE_BURST);
    }
}
