package net.rose.customplugin.feature.rank;

import net.rose.customplugin.feature.season.SeasonCarryover;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;
import java.util.UUID;

/**
 * The Season 1 rank (advent day 25): a LuckPerms group that inherits {@code default} and has a higher weight and its own
 * prefix. Who owns it is kept by {@link SeasonCarryover}, and it is handed out again in every new season. LuckPerms is
 * driven through its console commands, so the plugin still runs without it. Settings are {@code season1-rank.*} in config.yml.
 * The group used to be called {@code og}; its owners are moved over once.
 */
public final class Season1Rank implements Listener {

    private static final long SETUP_DELAY_TICKS = 40L;
    private static final long JOIN_DELAY_TICKS = 60L;

    private final JavaPlugin plugin;
    private final SeasonCarryover carryover;

    public Season1Rank(JavaPlugin plugin, SeasonCarryover carryover) {
        this.plugin = plugin;
        this.carryover = carryover;
    }

    /** Creates the group if it is missing and applies the config's weight and prefix to it. */
    public void setupGroup() {
        // Creating first and configuring a moment later, because LuckPerms runs its commands in the background.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!hasLuckPerms()) {
                plugin.getLogger().warning("LuckPerms is not installed: the Season 1 rank is saved but can't be given yet.");
                return;
            }
            lp("creategroup " + group());
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                int weight = plugin.getConfig().getInt("season1-rank.weight", 2);
                String prefix = plugin.getConfig().getString("season1-rank.prefix", "&#E43A96[&#D52F89S&#C7247C1&#B8196F] &#CDCDCD&lP&#C6C5C5&ll&#BFBDBD&la&#B9B4B4&ly&#B2ACAC&le&#ABA4A4&lr ").replace("\"", "")
                        // A reset at the end would turn the name white: it has to carry on the prefix's last color.
                        // Stripped here too, because existing servers still have it in their config.
                        .replaceAll("(?i)(&r)+$", "");
                lp("group " + group() + " parent add default");
                lp("group " + group() + " setweight " + weight);
                lp("group " + group() + " meta setprefix " + weight + " \"" + prefix + "\"");
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    moveOldOwners();
                    if (TabSorting.placeAboveDefault(plugin, group(), oldGroup())) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "tab reload");
                    }
                }, SETUP_DELAY_TICKS);
            }, SETUP_DELAY_TICKS);
        });
    }

    /** Gives the player the Season 1 rank, now and in later seasons. */
    public void award(Player player) {
        carryover.recordSeason1(player.getUniqueId(), player.getName());
        give(player);
    }

    /** Hands the rank to an owner who does not have it yet this season. */
    public void restore(Player player) {
        if (carryover.isSeason1Due(player.getUniqueId())) give(player);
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
        carryover.markSeason1Granted(player.getUniqueId());
    }

    /** Swaps the old group for the new one on everyone who already has it. Runs once. */
    private void moveOldOwners() {
        String old = oldGroup();
        if (old.equals(group()) || carryover.isSeason1Renamed()) return;
        for (UUID uuid : carryover.season1Owners()) {
            if (!carryover.isSeason1Due(uuid)) lp("user " + uuid + " parent add " + group());
            lp("user " + uuid + " parent remove " + old);
        }
        carryover.markSeason1Renamed();
    }

    private String oldGroup() {
        return plugin.getConfig().getString("og-rank.group", "og").toLowerCase(Locale.ROOT);
    }

    private String group() {
        return plugin.getConfig().getString("season1-rank.group", "season1").toLowerCase(Locale.ROOT);
    }

    private static boolean hasLuckPerms() {
        return Bukkit.getPluginManager().isPluginEnabled("LuckPerms");
    }

    private static void lp(String arguments) {
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp " + arguments);
    }
}
