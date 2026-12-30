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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * /raffle [buy &lt;tickets&gt;|claim]: the first ticket starts the clock. When it runs out one ticket wins the winner's share
 * of the pot (the rest is gone). With too few players everyone is refunded. The pot survives restarts.
 * Admins can test it with /raffle debug (info, fake, time, draw, win, cancel, wins).
 */
public final class Raffle implements Listener, CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.prestige.admin";
    private static final List<String> DEBUG = List.of("info", "fake", "time", "draw", "win", "cancel", "wins");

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
        if (args.length >= 1 && args[0].equalsIgnoreCase("debug")) {
            if (sender.hasPermission(ADMIN)) debug(sender, args);
            else sender.sendMessage(Component.text("You don't have permission.", NamedTextColor.RED));
            return true;
        }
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
        if (tickets.size() < setting("min-players", 2)) cancel("Raffle cancelled, not enough players. Tokens refunded.");
        else draw(randomWinner());
    }

    private int totalTickets() {
        return tickets.values().stream().mapToInt(Integer::intValue).sum();
    }

    private UUID randomWinner() {
        int roll = ThreadLocalRandom.current().nextInt(totalTickets());
        for (Map.Entry<UUID, Integer> entry : tickets.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        throw new IllegalStateException("No raffle tickets");
    }

    private void draw(UUID winner) {
        int prize = Math.max(1, (int) (pot * prestige.plugin.getConfig().getDouble("raffle.winner-share", 0.5)));
        if (!isFake(winner)) {
            PrestigeData data = prestige.store.get(winner);
            data.raffleWins++;
        }
        Bukkit.broadcast(Component.text(name(winner) + " won " + prize + " kill token(s) in the 50/50 raffle!",
                NamedTextColor.GOLD));
        owe(winner, prize);
        reset();
    }

    /** Refunds every ticket and ends the raffle. */
    private void cancel(String message) {
        int each = pot / totalTickets(); // price paid per ticket, even if the config changed since
        tickets.forEach((id, count) -> owe(id, count * each));
        Bukkit.broadcast(Component.text(message, NamedTextColor.YELLOW));
        reset();
    }

    private void reset() {
        tickets.clear();
        pot = 0;
        save();
    }

    /** Debug entries use ids no real player can have. */
    private static boolean isFake(UUID id) {
        return id.getMostSignificantBits() == 0;
    }

    private static String name(UUID id) {
        if (isFake(id)) return "TestPlayer" + id.getLeastSignificantBits();
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name == null ? id.toString() : name;
    }

    /** /raffle debug ...: works from the console too. */
    private void debug(CommandSender sender, String[] args) {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (action) {
            case "info" -> {
                if (tickets.isEmpty()) {
                    reply(sender, "No raffle running.");
                    return;
                }
                long seconds = Math.max(0, (endsAt - System.currentTimeMillis()) / 1000);
                reply(sender, "Pot: " + pot + " | Draw in " + seconds + "s | Min players: " + setting("min-players", 2));
                tickets.forEach((id, count) -> reply(sender, " - " + name(id) + ": " + count + " ticket(s)"));
            }
            case "fake" -> {
                int amount = args.length >= 3 ? number(args[2]) : 1;
                if (amount < 1) {
                    reply(sender, "Usage: /raffle debug fake [tickets]");
                    return;
                }
                long next = 1;
                while (tickets.containsKey(new UUID(0, next))) next++;
                UUID id = new UUID(0, next);
                enter(id, amount);
                reply(sender, "Added " + name(id) + " with " + amount + " ticket(s). Pot: " + pot);
            }
            case "time" -> {
                int seconds = args.length >= 3 ? number(args[2]) : -1;
                if (tickets.isEmpty() || seconds < 0) {
                    reply(sender, "Usage: /raffle debug time <seconds> (while a raffle is running)");
                    return;
                }
                endsAt = System.currentTimeMillis() + seconds * 1000L;
                save();
                reply(sender, "Draw in " + seconds + "s.");
            }
            case "draw" -> {
                // Skips the minimum player count so one admin can test a draw.
                if (tickets.isEmpty()) reply(sender, "No raffle running.");
                else draw(randomWinner());
            }
            case "win" -> {
                Player target = args.length >= 3 ? Bukkit.getPlayerExact(args[2]) : null;
                if (target == null) {
                    reply(sender, "Usage: /raffle debug win <online player>");
                    return;
                }
                if (!tickets.containsKey(target.getUniqueId())) enter(target.getUniqueId(), 1);
                draw(target.getUniqueId());
            }
            case "cancel" -> {
                if (tickets.isEmpty()) reply(sender, "No raffle running.");
                else cancel("Raffle cancelled by an admin. Tokens refunded.");
            }
            case "wins" -> {
                Player target = args.length >= 4 ? Bukkit.getPlayerExact(args[2]) : null;
                int wins = args.length >= 4 ? number(args[3]) : -1;
                if (target == null || wins < 0) {
                    reply(sender, "Usage: /raffle debug wins <online player> <amount>");
                    return;
                }
                PrestigeData data = prestige.data(target);
                data.raffleWins = wins;
                prestige.store.save(data);
                reply(sender, target.getName() + " now has " + wins + " raffle win(s).");
            }
            default -> reply(sender, "/raffle debug <" + String.join("|", DEBUG) + ">");
        }
    }

    /** Adds free tickets (debug only); the pot grows as if they had been paid for. */
    private void enter(UUID id, int amount) {
        if (tickets.isEmpty()) endsAt = System.currentTimeMillis() + setting("draw-minutes", 10) * 60_000L;
        tickets.merge(id, amount, Integer::sum);
        pot += amount * setting("ticket-price", 1);
        save();
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void reply(CommandSender sender, String text) {
        sender.sendMessage(Component.text(text, NamedTextColor.YELLOW));
    }

    private void owe(UUID id, int amount) {
        if (isFake(id)) return;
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
        boolean admin = sender.hasPermission(ADMIN);
        if (args.length == 1) return admin ? List.of("buy", "claim", "debug") : List.of("buy", "claim");
        if (!admin || !args[0].equalsIgnoreCase("debug")) return List.of();
        if (args.length == 2) return DEBUG;
        // null lets the server suggest player names.
        boolean wantsPlayer = args.length == 3 && (args[1].equalsIgnoreCase("win") || args[1].equalsIgnoreCase("wins"));
        return wantsPlayer ? null : List.of();
    }
}
