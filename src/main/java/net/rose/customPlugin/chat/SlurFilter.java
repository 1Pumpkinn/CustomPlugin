package net.rose.customPlugin.chat;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Anti-slur: a player who types a listed slur is tempbanned straight away (anti-slur.command in config.yml, by default
 * {@code advancedbanz:tempban <player> 14d <reason>}) and the message never reaches the chat.
 *
 * <p>A server can't take a screenshot of a player's screen, so the proof is a text file instead: the last few chat
 * lines (including the slur) plus the tail of logs/latest.log, written to plugins/CustomPlugin/slur-evidence/. IP
 * addresses in the log lines are masked.
 *
 * <p>Matching is done by {@link SlurDetector}. Players with customplugin.antislur.bypass are never checked.
 */
public final class SlurFilter implements Listener {

    private static final String PATH = "anti-slur.";
    private static final String BYPASS = "customplugin.antislur.bypass";
    private static final String NOTIFY = "customplugin.antislur.notify";
    private static final long LOG_TAIL_BYTES = 64 * 1024;

    private final JavaPlugin plugin;
    private final ArrayDeque<String> recentChat = new ArrayDeque<>();
    private final Set<UUID> handling = ConcurrentHashMap.newKeySet();
    private final Map<UUID, List<Fragment>> fragments = new ConcurrentHashMap<>();
    private static final int MAX_FRAGMENTS = 8;

    private record Fragment(String text, long sentAt) {
    }

    // The detector is rebuilt when the lists in the config change (e.g. after /customplugin reload).
    private SlurDetector detector;
    private List<String> lastWords = List.of();
    private List<String> lastWhole = List.of();
    private List<String> lastAllowed = List.of();
    private List<String> lastExempt = List.of();

    public SlurFilter(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    // ---- events -----------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!enabled()) return;
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        if (check(event.getPlayer(), text, "chat")) event.setCancelled(true);
    }

    /** Remembers what was said, so the evidence shows what led up to the slur. Only messages that were really sent. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChatSent(AsyncChatEvent event) {
        if (!enabled()) return;
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        remember("<" + event.getPlayer().getName() + "> " + text);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!enabled()) return;
        String message = event.getMessage().trim();
        if (message.startsWith("/")) message = message.substring(1);
        int space = message.indexOf(' ');
        if (space < 0) return;
        String label = message.substring(0, space).toLowerCase(Locale.ROOT);
        if (label.startsWith("minecraft:")) label = label.substring("minecraft:".length());
        if (!plugin.getConfig().getStringList(PATH + "check-commands").contains(label)) return;
        if (check(event.getPlayer(), message.substring(space + 1), "command /" + label)) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        handling.remove(event.getPlayer().getUniqueId());
        fragments.remove(event.getPlayer().getUniqueId());
    }

    // ---- detection and punishment ------------------------------------------------------------------------------

    /** Returns true when the message holds a slur and must be blocked (in dry-run mode it never blocks). */
    private boolean check(Player player, String text, String source) {
        if (player.hasPermission(BYPASS)) return false;
        SlurDetector.Match match = detector().find(text);
        if (match == null && source.equals("chat")) match = checkFragments(player.getUniqueId(), text);
        if (match == null) return false;
        String term = match.term();
        String used = match.used();

        boolean dryRun = plugin.getConfig().getBoolean(PATH + "dry-run", false);
        if (dryRun) {
            plugin.getLogger().info("[anti-slur dry-run] " + player.getName() + " used the slur \"" + used + "\" (listed word: "
                    + term + ") in " + source + ": " + text);
            return false;
        }
        // A second message sent before the ban lands only gets blocked, not punished twice.
        if (!handling.add(player.getUniqueId())) return true;

        List<String> chatBefore = snapshot();
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
        String duration = plugin.getConfig().getString(PATH + "duration", "14d");
        String reason = plugin.getConfig().getString(PATH + "reason", "Using a slur in chat");
        String command = plugin.getConfig().getString(PATH + "command", "advancedbanz:tempban {player} {duration} {reason}")
                .replace("{player}", player.getName())
                .replace("{duration}", duration)
                .replace("{reason}", reason);
        if (command.startsWith("/")) command = command.substring(1);
        final String banCommand = command;

        String name = player.getName();
        UUID uuid = player.getUniqueId();
        String offending = "<" + name + "> " + text;

        try {
            // Commands have to run on the main thread (the chat event is async).
            Bukkit.getScheduler().runTask(plugin, () -> punish(uuid, name, term, used, source, banCommand, duration));
            Bukkit.getScheduler().runTaskAsynchronously(plugin,
                    () -> writeEvidence(name, uuid, time, source, term, used, banCommand, chatBefore, offending));
        } catch (RuntimeException e) { // the plugin is shutting down and can no longer schedule tasks
            handling.remove(uuid);
        }
        return true;
    }

    /** Catches a word sent in pieces. Any longer message, or a long enough pause, starts over. */
    private SlurDetector.Match checkFragments(UUID uuid, String text) {
        long window = plugin.getConfig().getLong(PATH + "split-message-seconds", 20) * 1000L;
        if (window <= 0 || !SlurDetector.isFragment(text)) {
            fragments.remove(uuid);
            return null;
        }
        long now = System.currentTimeMillis();
        SlurDetector current = detector();
        SlurDetector.Match[] found = new SlurDetector.Match[1];
        fragments.compute(uuid, (id, old) -> {
            List<Fragment> recent = new ArrayList<>();
            if (old != null) {
                for (Fragment fragment : old) if (now - fragment.sentAt() <= window) recent.add(fragment);
            }
            recent.add(new Fragment(text, now));
            while (recent.size() > MAX_FRAGMENTS) recent.remove(0);
            found[0] = current.findAcross(recent.stream().map(Fragment::text).toList());
            return found[0] == null ? recent : null;
        });
        return found[0];
    }

    private void punish(UUID uuid, String name, String term, String used, String source, String command, String duration) {
        String what = "slur used: \"" + used + "\" (listed word: " + term + ")";
        boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        if (!ok) {
            plugin.getLogger().warning("Anti-slur: " + name + " used a slur but the ban command did not run (\"" + command + "\"); "
                    + what + ". Check anti-slur.command in config.yml: the name before the colon has to match your ban plugin.");
        } else {
            plugin.getLogger().info("Anti-slur: " + name + " was tempbanned for " + duration + " (" + source + "), " + what + ".");
        }
        Component notice = Component.text("[Anti-slur] ", NamedTextColor.RED)
                .append(Component.text(name + (ok ? " was tempbanned for " + duration : " used a slur but the ban command failed")
                        + ". Evidence is in plugins/CustomPlugin/slur-evidence/.", NamedTextColor.GRAY));
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission(NOTIFY)) staff.sendMessage(notice);
        }
        // Forget the player a few seconds later, in case the ban failed and they try again.
        Bukkit.getScheduler().runTaskLater(plugin, () -> handling.remove(uuid), 100L);
    }

    // ---- evidence ---------------------------------------------------------------------------------------------

    private void remember(String line) {
        int keep = Math.max(1, plugin.getConfig().getInt(PATH + "evidence.chat-lines", 15));
        String stamped = "[" + new SimpleDateFormat("HH:mm:ss").format(new Date()) + "] " + line;
        synchronized (recentChat) {
            recentChat.addLast(stamped);
            while (recentChat.size() > keep) recentChat.removeFirst();
        }
    }

    private List<String> snapshot() {
        synchronized (recentChat) {
            return new ArrayList<>(recentChat);
        }
    }

    private void writeEvidence(String name, UUID uuid, String time, String source, String term, String used, String command,
                               List<String> chatBefore, String offending) {
        StringBuilder out = new StringBuilder();
        out.append("Anti-slur evidence\n");
        out.append("Player:      ").append(name).append(" (").append(uuid).append(")\n");
        out.append("Time:        ").append(time).append('\n');
        out.append("Source:      ").append(source).append('\n');
        out.append("Slur used:   ").append(used).append("   <- exactly as the player typed it\n");
        out.append("Listed word: ").append(term).append('\n');
        out.append("Action:      ").append(command).append("\n\n");

        out.append("--- Chat leading up to it (oldest first) ---\n");
        for (String line : chatBefore) out.append(line).append('\n');
        out.append(">>> ").append(offending).append("   <<< blocked, never shown to players\n\n");

        int logLines = plugin.getConfig().getInt(PATH + "evidence.log-lines", 20);
        if (logLines > 0) {
            out.append("--- Last ").append(logLines).append(" lines of logs/latest.log (IP addresses hidden) ---\n");
            for (String line : tailOfLog(logLines)) out.append(maskIps(line)).append('\n');
        }

        try {
            File dir = new File(plugin.getDataFolder(), "slur-evidence");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("could not create " + dir.getPath());
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
            String safeName = name.replaceAll("[^A-Za-z0-9_.-]", "_");
            Files.writeString(new File(dir, stamp + "_" + safeName + ".txt").toPath(), out.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().warning("Anti-slur: could not save the evidence for " + name + ": " + e.getMessage());
        }
    }

    private List<String> tailOfLog(int lines) {
        // plugins/CustomPlugin -> plugins -> the server folder
        File root = plugin.getDataFolder().getParentFile().getParentFile();
        File log = new File(root, "logs/latest.log");
        List<String> result = new ArrayList<>();
        if (!log.isFile()) {
            result.add("(logs/latest.log was not found)");
            return result;
        }
        try (RandomAccessFile file = new RandomAccessFile(log, "r")) {
            long start = Math.max(0, file.length() - LOG_TAIL_BYTES);
            file.seek(start);
            byte[] bytes = new byte[(int) (file.length() - start)];
            file.readFully(bytes);
            String[] all = new String(bytes, StandardCharsets.UTF_8).split("\r?\n");
            for (int i = Math.max(start > 0 ? 1 : 0, all.length - lines); i < all.length; i++) result.add(all[i]);
        } catch (IOException e) {
            result.add("(could not read logs/latest.log: " + e.getMessage() + ")");
        }
        return result;
    }

    private static String maskIps(String line) {
        return line.replaceAll("\\b\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?\\b", "x.x.x.x");
    }

    // ---- config -----------------------------------------------------------------------------------------------

    private boolean enabled() {
        return plugin.getConfig().getBoolean(PATH + "enabled", true);
    }

    private synchronized SlurDetector detector() {
        FileConfiguration config = plugin.getConfig();
        List<String> words = config.getStringList(PATH + "words");
        List<String> whole = config.getStringList(PATH + "whole-words");
        List<String> allowed = config.getStringList(PATH + "allowed-words");
        List<String> exempt = config.getStringList(PATH + "split-exempt-words");
        if (detector == null || !words.equals(lastWords) || !whole.equals(lastWhole) || !allowed.equals(lastAllowed)
                || !exempt.equals(lastExempt)) {
            detector = new SlurDetector(words, whole, allowed, exempt);
            lastExempt = exempt;
            lastWords = words;
            lastWhole = whole;
            lastAllowed = allowed;
        }
        return detector;
    }
}
