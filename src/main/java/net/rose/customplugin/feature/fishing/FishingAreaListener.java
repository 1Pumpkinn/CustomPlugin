package net.rose.customplugin.feature.fishing;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * Fishing only works inside the fishing area (/fishingarea). The bobber is what counts, not where the player
 * stands. When a bobber lands in water outside the area it is reeled in with a message, and a bite or catch
 * outside the area is cancelled as a backstop. Does nothing while no area is set.
 * Players with customplugin.fishingarea.bypass can fish anywhere.
 */
public final class FishingAreaListener implements Listener {

    private static final String BYPASS = "customplugin.fishingarea.bypass";
    private static final int MAX_WATCH_TICKS = 20 * 30;

    private final JavaPlugin plugin;
    private final FishingArea area;

    public FishingAreaListener(JavaPlugin plugin, FishingArea area) {
        this.plugin = plugin;
        this.area = area;
    }

    private boolean restricted(Player player) {
        return area.isDefined() && !player.hasPermission(BYPASS);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        if (!restricted(player)) return;
        FishHook hook = event.getHook();

        switch (event.getState()) {
            case FISHING -> watch(player, hook);
            case BITE -> {
                if (!area.contains(hook.getLocation())) event.setCancelled(true);
            }
            case CAUGHT_FISH -> {
                if (!area.contains(hook.getLocation())) {
                    event.setCancelled(true);
                    deny(player);
                }
            }
            default -> {
            }
        }
    }

    /** Waits for the bobber to land in water, then reels it in if that is outside the fishing area. */
    private void watch(Player player, FishHook hook) {
        new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                if (!hook.isValid() || !player.isOnline() || ++ticks > MAX_WATCH_TICKS) {
                    cancel();
                    return;
                }
                if (hook.getHookedEntity() != null) {
                    cancel();
                    return;
                }
                if (!hook.isInWater()) return; // still flying, or landed on the ground (nothing to catch there)
                if (!area.contains(hook.getLocation())) {
                    hook.remove();
                    deny(player);
                }
                cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void deny(Player player) {
        player.sendActionBar(Component.text("You can only fish in the fishing area.", NamedTextColor.RED));
    }
}
