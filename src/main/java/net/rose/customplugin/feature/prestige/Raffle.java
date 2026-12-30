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
 * Admins can try it with /raffle test (deposit, bot, info, time, draw, cancel). The test raffle is separate from the
 * live one: only admins see it, and every deposited token is handed back when it ends.
 */
public final class Raffle implements Listener, CommandExecutor, TabCompleter {

    private static final String ADMIN = "customplugin.prestige.admin";
    private static final List<String> TEST = List.of("deposit", "bot", "info", "time", "draw", "cancel");

    private final Prestige prestige;
    private final KillToken killToken;
    private final File file;
    private final Pool live = new Pool(false);
    private final Pool test = new Pool(true);

    private static final class Pool {
        final boolean test;
        final Map<UUID, Integer> tickets = new LinkedHashMap<>();
        int pot;
        long endsAt;

        Pool(boolean test) {
            this.test = test;
        }

        int totalTickets() {
            return tickets.values().stream().mapToInt(Integer::intValue).sum();
        }

        long secondsLeft() {
            return Math.max(0, (endsAt - System.currentTimeMillis()) / 1000);
        }
    }

    public Raffle(Prestige prestige, KillToken killToken) {
        this.prestige = prestige;
        this.killToken = killToken;
        this.file = new File(prestige.plugin.getDataFolder(), "raffle-data.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        load(live, yaml);
        load(test, yaml.getConfigurationSection("test"));
        removeOldDebugEntries();
        Bukkit.getScheduler().runTaskTimer(prestige.plugin, () -> {
            tick(live);
            tick(test);
        }, 100L, 20L);
    }

    private static void load(Pool pool, ConfigurationSection yaml) {
        if (yaml == null) return;
        pool.pot = yaml.getInt("pot");
        pool.endsAt = yaml.getLong("ends-at");
        ConfigurationSection saved = yaml.getConfigurationSection("tickets");
        if (saved != null) {
            saved.getKeys(false).forEach(key -> pool.tickets.put(UUID.fromString(key), saved.getInt(key)));
        }
    }

    /** The old debug command put fake players in the live pot; take them and their free tokens back out. */
    private void removeOldDebugEntries() {
        if (live.tickets.keySet().stream().noneMatch(Raffle::isFake)) return;
        int each = live.pot / live.totalTickets();
        live.tickets.entrySet().removeIf(entry -> {
            if (!isFake(entry.getKey())) return false;
            live.pot -= each * entry.getValue();
            return true;
        });
        save();
    }

    private int setting(String name, int fallback) {
        return prestige.plugin.getConfig().getInt("raffle." + name, fallback);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("test")) {
            if (sender.hasPermission(ADMIN)) test(sender, args);
            else sender.sendMessage(Component.text("You don't have permission.", NamedTextColor.RED));
            return true;
        }
        if (!(sender instanceof Player player)) return true;
        if (args.length >= 1 && args[0].equalsIgnoreCase("claim")) {
            pay(player);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("buy")) {
            buy(live, player, args.length >= 2 ? number(args[1]) : 1);
            return true;
        }
        if (live.tickets.isEmpty()) {
            tell(player, "No raffle running. /raffle buy <tickets> starts one (" + setting("ticket-price", 1)
                    + " kill token(s) each).");
        } else {
            long seconds = live.secondsLeft();
            tell(player, "Pot: " + live.pot + " | Your tickets: " + live.tickets.getOrDefault(player.getUniqueId(), 0)
                    + " | Players: " + live.tickets.size() + " | Draw in " + seconds / 60 + "m " + seconds % 60 + "s");
        }
        return true;
    }

    private void buy(Pool pool, Player player, int amount) {
        int owned = pool.tickets.getOrDefault(player.getUniqueId(), 0);
        int max = setting("max-tickets", 10);
        if (amount < 1 || amount > max - owned) {
            tell(player, "You can buy up to " + Math.max(0, max - owned) + " more ticket(s).");
            return;
        }
        int cost = amount * setting("ticket-price", 1);
        if (!killToken.take(player.getInventory(), cost)) {
            tell(player, "You need " + cost + " kill token(s).");
            return;
        }
        boolean first = pool.tickets.isEmpty();
        enter(pool, player.getUniqueId(), amount);
        if (first) announce(pool, player.getName() + " started a 50/50 raffle! "
                + (pool.test ? "/raffle test deposit" : "/raffle buy"), NamedTextColor.GOLD);
        tell(player, (pool.test ? "[Test] Deposited " + cost + " kill token(s) for " : "Bought ")
                + amount + " ticket(s). Pot: " + pool.pot);
    }

    private void enter(Pool pool, UUID id, int amount) {
        if (pool.tickets.isEmpty()) {
            pool.endsAt = System.currentTimeMillis() + setting("draw-minutes", 10) * 60_000L;
        }
        pool.tickets.merge(id, amount, Integer::sum);
        pool.pot += amount * setting("ticket-price", 1);
        save();
    }

    private void tick(Pool pool) {
        if (pool.tickets.isEmpty() || System.currentTimeMillis() < pool.endsAt) return;
        if (pool.tickets.size() < setting("min-players", 2)) {
            cancel(pool, "Raffle cancelled, not enough players. Tokens refunded.");
        } else {
            draw(pool, randomWinner(pool));
        }
    }

    private UUID randomWinner(Pool pool) {
        int roll = ThreadLocalRandom.current().nextInt(pool.totalTickets());
        for (Map.Entry<UUID, Integer> entry : pool.tickets.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        throw new IllegalStateException("No raffle tickets");
    }

    private void draw(Pool pool, UUID winner) {
        int prize = Math.max(1, (int) (pool.pot * prestige.plugin.getConfig().getDouble("raffle.winner-share", 0.5)));
        if (pool.test) {
            announce(pool, name(winner) + " would win " + prize + " of " + pool.pot
                    + " kill token(s). Deposits returned.", NamedTextColor.GOLD);
            refund(pool);
            return;
        }
        PrestigeData data = prestige.store.get(winner);
        data.raffleWins++;
        announce(pool, name(winner) + " won " + prize + " kill token(s) in the 50/50 raffle!", NamedTextColor.GOLD);
        owe(winner, prize);
        reset(pool);
    }

    private void cancel(Pool pool, String message) {
        announce(pool, message, NamedTextColor.YELLOW);
        refund(pool);
    }

    /** Gives every ticket's price back and ends the raffle. */
    private void refund(Pool pool) {
        int each = pool.pot / pool.totalTickets(); // price paid per ticket, even if the config changed since
        pool.tickets.forEach((id, count) -> owe(id, count * each));
        reset(pool);
    }

    private void reset(Pool pool) {
        pool.tickets.clear();
        pool.pot = 0;
        save();
    }

    /** Test raffle messages only go to admins and the console. */
    private static void announce(Pool pool, String message, NamedTextColor color) {
        if (!pool.test) {
            Bukkit.broadcast(Component.text(message, color));
            return;
        }
        Component text = Component.text("[Test] " + message, color);
        Bukkit.getConsoleSender().sendMessage(text);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission(ADMIN)) online.sendMessage(text);
        }
    }

    /** Bots use ids no real player can have. */
    private static boolean isFake(UUID id) {
        return id.getMostSignificantBits() == 0;
    }

    private static String name(UUID id) {
        if (isFake(id)) return "Bot" + id.getLeastSignificantBits();
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name == null ? id.toString() : name;
    }

    /** /raffle test ...: everything but deposit also works from the console. */
    private void test(CommandSender sender, String[] args) {
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (action) {
            case "deposit" -> {
                if (sender instanceof Player player) buy(test, player, args.length >= 3 ? number(args[2]) : 1);
                else reply(sender, "Only a player can deposit kill tokens.");
            }
            case "bot" -> {
                int amount = args.length >= 3 ? number(args[2]) : 1;
                if (amount < 1 || amount > setting("max-tickets", 10)) {
                    reply(sender, "Usage: /raffle test bot [1-" + setting("max-tickets", 10) + " tickets]");
                    return;
                }
                long next = 1;
                while (test.tickets.containsKey(new UUID(0, next))) next++;
                UUID id = new UUID(0, next);
                enter(test, id, amount);
                reply(sender, "Added " + name(id) + " with " + amount + " ticket(s). Pot: " + test.pot);
            }
            case "info" -> {
                if (test.tickets.isEmpty()) {
                    reply(sender, "No test raffle running.");
                    return;
                }
                reply(sender, "Pot: " + test.pot + " | Draw in " + test.secondsLeft() + "s | Min players: "
                        + setting("min-players", 2));
                test.tickets.forEach((id, count) -> reply(sender, " - " + name(id) + ": " + count + " ticket(s)"));
            }
            case "time" -> {
                int seconds = args.length >= 3 ? number(args[2]) : -1;
                if (test.tickets.isEmpty() || seconds < 0) {
                    reply(sender, "Usage: /raffle test time <seconds> (while a test raffle is running)");
                    return;
                }
                test.endsAt = System.currentTimeMillis() + seconds * 1000L;
                save();
                reply(sender, "Draw in " + seconds + "s.");
            }
            case "draw" -> {
                // Skips the minimum player count so one admin can test a draw.
                if (test.tickets.isEmpty()) reply(sender, "No test raffle running.");
                else draw(test, randomWinner(test));
            }
            case "cancel" -> {
                if (test.tickets.isEmpty()) reply(sender, "No test raffle running.");
                else cancel(test, "Raffle cancelled by an admin. Tokens refunded.");
            }
            default -> reply(sender, "/raffle test <" + String.join("|", TEST) + ">");
        }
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
        store(live, yaml);
        store(test, yaml.createSection("test"));
        AsyncFiles.write(prestige.plugin, file, yaml.saveToString());
    }

    private static void store(Pool pool, ConfigurationSection yaml) {
        yaml.set("pot", pool.pot);
        yaml.set("ends-at", pool.endsAt);
        pool.tickets.forEach((id, count) -> yaml.set("tickets." + id, count));
    }

    private static void tell(Player player, String text) {
        player.sendMessage(Component.text(text, NamedTextColor.YELLOW));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission(ADMIN);
        if (args.length == 1) return admin ? List.of("buy", "claim", "test") : List.of("buy", "claim");
        if (admin && args.length == 2 && args[0].equalsIgnoreCase("test")) return TEST;
        return List.of();
    }
}
