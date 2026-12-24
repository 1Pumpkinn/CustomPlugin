package net.rose.customPlugin.rank;

import net.rose.customPlugin.season.SeasonCarryover;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

/**
 * The OG rank (advent day 25): a LuckPerms group that inherits {@code default} and has a higher weight and its own
 * prefix. Who owns it is kept by {@link SeasonCarryover}, and it is handed out again in every new season. LuckPerms is
 * driven through its console commands, so the plugin still runs without it. Settings are {@code og-rank.*} in config.yml.
 */
public final class OgRank implements Listener {

    private static final long SETUP_DELAY_TICKS = 40L;
    private static final long JOIN_DELAY_TICKS = 60L;

    private final JavaPlugin plugin;
    private final SeasonCarryover carryover;

    public OgRank(JavaPlugin plugin, SeasonCarryover carryover) {
        this.plugin = plugin;
        this.carryover = carryover;
    }

    /** Creates the group if it is missing and applies the config's weight and prefix to it. */
    public void setupGroup() {
        // Creating first and configuring a moment later, because LuckPerms runs its commands in the background.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!hasLuckPerms()) {
                plugin.getLogger().warning("LuckPerms is not installed: the OG rank is saved but can't be given yet.");
                return;
            }
            lp("creategroup " + group());
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                int weight = plugin.getConfig().getInt("og-rank.weight", 2);
                String prefix = plugin.getConfig().getString("og-rank.prefix", "&#FF5C95&lS&#FF4D89&le&#FF3D7D&la&#FF2E73&ls&#FF1F67&lo&#FF0F5C&ln &#FF0050&l1 &r").replace("\"", "");
                lp("group " + group() + " parent add default");
                lp("group " + group() + " setweight " + weight);
                lp("group " + group() + " meta setprefix " + weight + " \"" + prefix + "\"");
            }, SETUP_DELAY_TICKS);
        });
    }

    /** Makes the player an OG, now and in later seasons. */
    public void award(Player player) {
        carryover.recordOg(player.getUniqueId(), player.getName());
        give(player);
    }

    /** Hands the rank to an OG who does not have it yet this season. */
    public void restore(Player player) {
        if (carryover.isOgDue(player.getUniqueId())) give(player);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) restore(player);
        }, JOIN_DELAY_TICKS);
    }

    private void give(Player player) {
        // Without LuckPerms the player stays due, and gets the rank on a later join.
        if (!hasLuckPerms()) return;
        lp("user " + player.getUniqueId() + " parent add " + group());
        carryover.markOgGranted(player.getUniqueId());
    }

    private String group() {
        return plugin.getConfig().getString("og-rank.group", "og").toLowerCase(Locale.ROOT);
    }

    private static boolean hasLuckPerms() {
        return Bukkit.getPluginManager().isPluginEnabled("LuckPerms");
    }

    private static void lp(String arguments) {
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp " + arguments);
    }
}
