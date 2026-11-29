package net.rose.customPlugin.listener.player;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.item.WeaponRegistry;
import net.rose.customPlugin.item.misc.KillToken;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A catch has a small chance (fishing.weapon-chance-percent in config.yml, 0.1 by default) to be a random custom
 * weapon, and a bigger one (fishing.kill-token-chance-percent, 5 by default) to be a kill token, instead of what the
 * vanilla loot gave.
 */
public final class FishingWeaponListener implements Listener {

    private final JavaPlugin plugin;
    private final WeaponRegistry registry;
    private final KillToken killToken;

    public FishingWeaponListener(JavaPlugin plugin, WeaponRegistry registry, KillToken killToken) {
        this.plugin = plugin;
        this.registry = registry;
        this.killToken = killToken;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (!(event.getCaught() instanceof Item caught)) return;
        if (!plugin.getConfig().getBoolean("fishing.enabled", true)) return;

        Player player = event.getPlayer();
        if (roll("fishing.weapon-chance-percent", 500000000)) {
            List<String> ids = new ArrayList<>(registry.ids());
            ItemStack weapon = ids.isEmpty() ? null : registry.create(ids.get(ThreadLocalRandom.current().nextInt(ids.size())));
            if (weapon != null) {
                caught.setItemStack(weapon);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                player.sendMessage(Component.text("You fished up ", NamedTextColor.GOLD)
                        .append(weapon.displayName()).append(Component.text("!", NamedTextColor.GOLD)));
                return;
            }
        }

        if (roll("fishing.kill-token-chance-percent", 5.0)) {
            ItemStack token = killToken.create();
            caught.setItemStack(token);
            player.sendMessage(Component.text("You fished up ", NamedTextColor.GOLD)
                    .append(token.displayName()).append(Component.text("!", NamedTextColor.GOLD)));
        }
    }

    private boolean roll(String path, double defaultPercent) {
        double percent = plugin.getConfig().getDouble(path, defaultPercent);
        return percent > 0 && ThreadLocalRandom.current().nextDouble() * 100.0 < percent;
    }
}
