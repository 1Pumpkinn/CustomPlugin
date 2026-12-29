package net.rose.customplugin.feature.prestige;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.util.AsyncFiles;
import net.rose.customplugin.weapon.killtoken.KillToken;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * /raffle [buy &lt;tickets&gt;|claim]: the first ticket starts the clock. When it runs out one ticket wins the winner's share
 * of the pot (the rest is gone). With too few players everyone is refunded. The pot survives restarts.
 */
public final class Raffle implements Listener, CommandExecutor, TabCompleter {

    private final Prestige prestige;
    private final KillToken killToken;
    private final File file;
    private final Map<UUID, Integer> tickets = new LinkedHashMap<>();
    private int pot;
    private long endsAt;

    public Raffle(Prestige prestige, KillToken killToken) {
        this.prestige = prestige;
        this.killToken = killToken;
        this.file = new File(prestige.plugin.getDataFolder(), "raffle-data.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        pot = yaml.getInt("pot");
        endsAt = yaml.getLong("ends-at");
        ConfigurationSection saved = yaml.getConfigurationSection("tickets");
        if (saved != null) {
            saved.getKeys(false).forEach(key -> tickets.put(UUID.fromString(key), saved.getInt(key)));
        }
        Bukkit.getScheduler().runTaskTimer(prestige.plugin, this::tick, 100L, 20L);
    }

    private int setting(String name, int fallback) {
        return prestige.plugin.getConfig().getInt("raffle." + name, fallback);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        if (args.length >= 1 && args[0].equalsIgnoreCase("claim")) {
            pay(player);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("buy")) {
            buy(player, args);
            return true;
        }
        if (tickets.isEmpty()) {
            tell(player, "No raffle running. /raffle buy <tickets> starts one (" + setting("ticket-price", 1)
                    + " kill token(s) each).");
        } else {
            long seconds = Math.max(0, (endsAt - System.currentTimeMillis()) / 1000);
            tell(player, "Pot: " + pot + " | Your tickets: " + tickets.getOrDefault(player.getUniqueId(), 0)
                    + " | Players: " + tickets.size() + " | Draw in " + seconds / 60 + "m " + seconds % 60 + "s");
        }
        return true;
    }

    private void buy(Player player, String[] args) {
        int amount = 1;
        if (args.length >= 2) {
            try {
                amount = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                amount = 0;
            }
        }
        int owned = tickets.getOrDefault(player.getUniqueId(), 0);
        int max = setting("max-tickets", 10);
        if (amount < 1 || amount > max - owned) {
            tell(player, "You can buy up to " + (max - owned) + " more ticket(s).");
            return;
        }
        int cost = amount * setting("ticket-price", 1);
        if (!killToken.take(player.getInventory(), cost)) {
            tell(player, "You need " + cost + " kill token(s).");
            return;
        }
        if (tickets.isEmpty()) {
            endsAt = System.currentTimeMillis() + setting("draw-minutes", 10) * 60_000L;
            Bukkit.broadcast(Component.text(player.getName() + " started a 50/50 raffle! /raffle buy",
                    NamedTextColor.GOLD));
        }
        tickets.put(player.getUniqueId(), owned + amount);
        pot += cost;
        save();
        tell(player, "Bought " + amount + " ticket(s). Pot: " + pot);
    }

    private void tick() {
        if (tickets.isEmpty() || System.currentTimeMillis() < endsAt) return;
        if (tickets.size() < setting("min-players", 2)) {
            int price = tickets.values().stream().mapToInt(Integer::intValue).sum();
            int each = pot / price; // price paid per ticket, even if the config changed since
            tickets.forEach((id, count) -> owe(id, count * each));
            Bukkit.broadcast(Component.text("Raffle cancelled, not enough players. Tokens refunded.",
                    NamedTextColor.YELLOW));
        } else {
            int roll = ThreadLocalRandom.current().nextInt(tickets.values().stream().mapToInt(Integer::intValue).sum());
            UUID winner = null;
            for (Map.Entry<UUID, Integer> entry : tickets.entrySet()) {
                roll -= entry.getValue();
                if (roll < 0) {
                    winner = entry.getKey();
                    break;
                }
            }
            int prize = Math.max(1, (int) (pot * prestige.plugin.getConfig().getDouble("raffle.winner-share", 0.5)));
            PrestigeData data = prestige.store.get(winner);
            data.raffleWins++;
            String name = Bukkit.getOfflinePlayer(winner).getName();
            Bukkit.broadcast(Component.text(name + " won " + prize + " kill token(s) in the 50/50 raffle!",
                    NamedTextColor.GOLD));
            owe(winner, prize);
        }
        tickets.clear();
        pot = 0;
        save();
    }

    private void owe(UUID id, int amount) {
        PrestigeData data = prestige.store.get(id);
        data.owedKillTokens += amount;
        prestige.store.save(data);
        Player online = Bukkit.getPlayer(id);
        if (online != null) pay(online);
    }

    /** Hands over as many owed tokens as fit; the rest waits for /raffle claim. */
    private void pay(Player player) {
        PrestigeData data = prestige.data(player);
        if (data.owedKillTokens <= 0) return;
        int left = 0;
        for (int owed = data.owedKillTokens; owed > 0; owed -= 64) {
            for (ItemStack rest : player.getInventory().addItem(killToken.create(Math.min(64, owed))).values()) {
                left += rest.getAmount();
            }
        }
        data.owedKillTokens = left;
        prestige.store.save(data);
        if (left > 0) tell(player, "Inventory full: " + left + " kill token(s) waiting, use /raffle claim.");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        pay(event.getPlayer());
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("pot", pot);
        yaml.set("ends-at", endsAt);
        tickets.forEach((id, count) -> yaml.set("tickets." + id, count));
        AsyncFiles.write(prestige.plugin, file, yaml.saveToString());
    }

    private static void tell(Player player, String text) {
        player.sendMessage(Component.text(text, NamedTextColor.YELLOW));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? List.of("buy", "claim") : List.of();
    }
}
