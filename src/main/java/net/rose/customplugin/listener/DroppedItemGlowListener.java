package net.rose.customplugin.listener;

import net.rose.customplugin.api.registry.Customs;
import net.rose.customplugin.weapon.killtoken.KillToken;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Makes dropped plugin items glow with a name. Weapons also get a colored particle beam visible from far away
 * ({@code dropped-item-beacon} in config.yml).
 */
public final class DroppedItemGlowListener implements Listener {

    private static final double BEAM_START_OFFSET = 0.5;

    private final String namespace;
    private final KillToken killToken;
    private final Customs customs;
    private final boolean beaconEnabled;
    private final boolean blink;
    private final double beaconHeight;
    private final double beaconSpacing;
    private final float particleSize;

    /** Weapons with beams and their color. */
    private final Map<Item, Particle.DustOptions> beacons = new HashMap<>();

    /** Blink state. */
    private boolean lit = true;

    public DroppedItemGlowListener(JavaPlugin plugin, KillToken killToken, Customs customs) {
        this.namespace = plugin.getName().toLowerCase(Locale.ROOT);
        this.killToken = killToken;
        this.customs = customs;
        this.beaconEnabled = plugin.getConfig().getBoolean("dropped-item-beacon.enabled", true);
        this.blink = plugin.getConfig().getBoolean("dropped-item-beacon.blink", true);
        this.beaconHeight = Math.max(1.0, plugin.getConfig().getDouble("dropped-item-beacon.height", 64.0));
        this.beaconSpacing = Math.max(0.5, plugin.getConfig().getDouble("dropped-item-beacon.spacing", 1.5));
        // client caps dust size at 4
        this.particleSize = (float) Math.max(0.5, Math.min(4.0, plugin.getConfig().getDouble("dropped-item-beacon.size", 2.5)));

        if (!beaconEnabled) return;
        // half a blink
        long interval = Math.max(1L, plugin.getConfig().getLong("dropped-item-beacon.interval-ticks", 10L));
        for (World world : plugin.getServer().getWorlds()) {
            for (Item item : world.getEntitiesByClass(Item.class)) {
                trackIfWeapon(item);
            }
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::pulse, interval, interval);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Item entity = event.getEntity();
        ItemStack stack = entity.getItemStack();
        if (!isPluginItem(stack)) return;

        entity.setGlowing(true);
        entity.customName(label(stack));
        entity.setCustomNameVisible(true);
        trackIfWeapon(entity);
    }

    /** Restores beams on chunk load. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!beaconEnabled) return;
        for (Entity entity : event.getEntities()) {
            if (entity instanceof Item item) trackIfWeapon(item);
        }
    }

    private void trackIfWeapon(Item item) {
        if (!beaconEnabled) return;
        ItemStack stack = item.getItemStack();
        if (!isPluginItem(stack) || killToken.isKillToken(stack)) return;

        Customs.WeaponInfo weapon = customs.identify(stack);
        int rgb = weapon == null ? NamedTextColor.WHITE.value() : weapon.color().value();
        beacons.put(item, new Particle.DustOptions(Color.fromRGB(rgb), particleSize));
    }

    private void pulse() {
        lit = !blink || !lit;
        Iterator<Map.Entry<Item, Particle.DustOptions>> iterator = beacons.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Item, Particle.DustOptions> entry = iterator.next();
            Item item = entry.getKey();
            if (!item.isValid()) {
                iterator.remove();
                continue;
            }
            if (!lit) continue;

            Particle.DustOptions dust = entry.getValue();
            Location at = item.getLocation();
            World world = at.getWorld();
            // cluster, then the beam
            world.spawnParticle(Particle.DUST, at.getX(), at.getY() + 0.3, at.getZ(),
                    8, 0.3, 0.3, 0.3, 0.0, dust, true);
            for (double dy = BEAM_START_OFFSET; dy <= beaconHeight; dy += beaconSpacing) {
                world.spawnParticle(Particle.DUST, at.getX(), at.getY() + dy, at.getZ(),
                        1, 0.0, 0.0, 0.0, 0.0, dust, true);
            }
        }
    }

    /** Has a plugin data tag. */
    private boolean isPluginItem(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasItemMeta()) return false;
        for (NamespacedKey key : stack.getItemMeta().getPersistentDataContainer().getKeys()) {
            if (key.getNamespace().equals(namespace)) return true;
        }
        return false;
    }

    private static Component label(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        Component name = meta.hasDisplayName()
                ? meta.displayName()
                : Component.translatable(stack.translationKey());
        if (stack.getAmount() > 1) {
            name = name.append(Component.text(" x" + stack.getAmount(), NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }
        return name;
    }
}
