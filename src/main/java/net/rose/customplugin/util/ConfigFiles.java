package net.rose.customplugin.util;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Config split across topic files, merged into one {@code getConfig()} so paths are unchanged. {@link #save}
 * writes sections back, keeping comments.
 */
public final class ConfigFiles {

    public static final String MAIN = "config.yml";

    /** File -> sections; the rest is config.yml. */
    private static final Map<String, List<String>> SPLIT = new LinkedHashMap<>();

    static {
        SPLIT.put("weapons.yml", List.of("weapons", "weapon-limit", "fishing"));
        SPLIT.put("shop.yml", List.of("shop", "shopkeepers"));
        SPLIT.put("combat.yml", List.of("combat"));
        SPLIT.put("events.yml", List.of("events"));
        SPLIT.put("advent.yml", List.of("advent"));
        SPLIT.put("contracts.yml", List.of("contracts"));
        SPLIT.put("prestige.yml", List.of("prestige", "raffle"));
        SPLIT.put("teams.yml", List.of("teams", "warp"));
        SPLIT.put("chat.yml", List.of("anti-slur"));
        SPLIT.put("ranks.yml", List.of("rank-keys", "season1-rank", "anon-mode", "name-colors", "nametags"));
        SPLIT.put("crate-settings.yml", List.of("crates"));
        SPLIT.put("boards.yml", List.of("leaderboard", "bounty"));
    }

    /** Last loaded files, to keep comments. */
    private static final Map<String, YamlConfiguration> LOADED = new HashMap<>();

    private ConfigFiles() {
    }

    /** All config files. */
    public static List<String> fileNames() {
        List<String> names = new ArrayList<>();
        names.add(MAIN);
        names.addAll(SPLIT.keySet());
        return names;
    }

    /** Writes missing files. */
    public static void installMissing(JavaPlugin plugin) {
        for (String name : fileNames()) {
            if (!new File(plugin.getDataFolder(), name).exists() && plugin.getResource(name) != null) {
                plugin.saveResource(name, false);
            }
        }
    }

    /** Overwrites all with defaults. */
    public static void installAll(JavaPlugin plugin) {
        for (String name : fileNames()) {
            if (plugin.getResource(name) != null) plugin.saveResource(name, true);
        }
    }

    /** Backs up configs to a new folder. */
    public static File backup(JavaPlugin plugin) throws IOException {
        File dir = new File(plugin.getDataFolder(), "config-backup-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()));
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IOException("could not create " + dir.getName());
        for (String name : fileNames()) {
            File file = new File(plugin.getDataFolder(), name);
            if (file.exists()) Files.copy(file.toPath(), new File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        return dir;
    }

    /** Merges files and sets defaults. */
    public static void load(JavaPlugin plugin, FileConfiguration config) {
        LOADED.clear();
        LOADED.put(MAIN, YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), MAIN)));
        for (String name : SPLIT.keySet()) {
            File file = new File(plugin.getDataFolder(), name);
            YamlConfiguration yaml = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
            LOADED.put(name, yaml);
            for (String path : yaml.getKeys(true)) {
                if (!yaml.isConfigurationSection(path)) config.set(path, yaml.get(path));
            }
        }
        config.setDefaults(jarDefaults(plugin));
    }

    /** Saves sections to their files. */
    public static void save(JavaPlugin plugin, FileConfiguration config) {
        Set<String> split = new LinkedHashSet<>();
        SPLIT.values().forEach(split::addAll);

        for (Map.Entry<String, List<String>> entry : SPLIT.entrySet()) {
            List<String> sections = entry.getValue();
            write(plugin, entry.getKey(), config, path -> sections.contains(top(path)));
        }
        // config.yml gets the rest, excluding split sections
        // left over from old single-file configs
        YamlConfiguration main = LOADED.computeIfAbsent(MAIN, name -> new YamlConfiguration());
        for (String section : split) main.set(section, null);
        write(plugin, MAIN, config, path -> !split.contains(top(path)));
    }

    private static void write(JavaPlugin plugin, String name, FileConfiguration config, Predicate<String> belongs) {
        YamlConfiguration yaml = LOADED.computeIfAbsent(name, key -> new YamlConfiguration());
        YamlConfiguration jar = jarFile(plugin, name);

        Set<String> wanted = new LinkedHashSet<>();
        for (String path : config.getKeys(true)) {
            if (!belongs.test(path) || config.isConfigurationSection(path)) continue;
            wanted.add(path);
            if (!yaml.contains(path, true)) copyComments(jar, yaml, path); // copy comments for new settings
            yaml.set(path, config.get(path));
        }
        for (String path : new ArrayList<>(yaml.getKeys(true))) {
            if (belongs.test(path) && !yaml.isConfigurationSection(path) && !wanted.contains(path)) yaml.set(path, null);
        }
        try {
            yaml.save(new File(plugin.getDataFolder(), name));
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save " + name + ": " + e.getMessage());
        }
    }

    /** Copies missing comments from the jar. */
    private static void copyComments(YamlConfiguration jar, YamlConfiguration yaml, String path) {
        StringBuilder prefix = new StringBuilder();
        for (String part : path.split("\\.")) {
            if (prefix.length() > 0) prefix.append('.');
            prefix.append(part);
            String current = prefix.toString();
            if (yaml.contains(current, true)) continue;
            List<String> above = jar.getComments(current);
            if (!above.isEmpty()) yaml.setComments(current, above);
            List<String> inline = jar.getInlineComments(current);
            if (!inline.isEmpty()) yaml.setInlineComments(current, inline);
        }
    }

    /** All jar defaults. */
    public static YamlConfiguration jarDefaults(JavaPlugin plugin) {
        YamlConfiguration merged = new YamlConfiguration();
        for (String name : fileNames()) {
            YamlConfiguration yaml = jarFile(plugin, name);
            for (String path : yaml.getKeys(true)) {
                if (!yaml.isConfigurationSection(path)) merged.set(path, yaml.get(path));
            }
        }
        return merged;
    }

    private static YamlConfiguration jarFile(JavaPlugin plugin, String name) {
        try (InputStream stream = plugin.getResource(name)) {
            if (stream == null) return new YamlConfiguration();
            return YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new YamlConfiguration();
        }
    }

    private static String top(String path) {
        int dot = path.indexOf('.');
        return dot < 0 ? path : path.substring(0, dot);
    }
}
