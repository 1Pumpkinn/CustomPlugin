package net.rose.customplugin.feature.rank;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TAB orders the player list by the {@code GROUPS:} list in its own config, and puts any group missing from that list
 * at the bottom, below {@code default}, whatever its LuckPerms weight is. This adds a rank to the list.
 */
final class TabSorting {

    private static final Pattern GROUPS_LINE = Pattern.compile("^(\\s*-\\s*[\"']?GROUPS:)([^\"'#]*)(.*)$");

    private TabSorting() {
    }

    /** Returns true if TAB's config was changed. The previous file is kept as config.yml.bak. */
    static boolean placeAboveDefault(JavaPlugin plugin, String group, String oldGroup) {
        File file = new File(plugin.getDataFolder().getParentFile(), "TAB/config.yml");
        if (!file.isFile()) return false;
        try {
            List<String> lines = new ArrayList<>(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
            boolean changed = false;
            boolean found = false;
            for (int i = 0; i < lines.size(); i++) {
                Matcher line = GROUPS_LINE.matcher(lines.get(i));
                if (!line.matches()) continue;
                List<String> entries = new ArrayList<>(Arrays.asList(line.group(2).trim().split("\\s*,\\s*")));
                if (!oldGroup.equalsIgnoreCase(group)) entries.removeIf(entry -> entry.equalsIgnoreCase(oldGroup));
                int fallback = indexOf(entries, "default");
                if (fallback < 0) continue;
                found = true;
                int current = indexOf(entries, group);
                if (current < 0 || current > fallback) {
                    if (current >= 0) entries.remove(current);
                    entries.add(fallback, group);
                }
                String updated = line.group(1) + String.join(",", entries) + line.group(3);
                if (updated.equals(lines.get(i))) continue;
                lines.set(i, updated);
                changed = true;
            }
            if (!found) {
                plugin.getLogger().warning("TAB's config has no GROUPS: sorting list with \"default\" in it, so put "
                        + group + " above default in TAB's sorting yourself.");
            }
            if (!changed) return false;
            Files.copy(file.toPath(), file.toPath().resolveSibling("config.yml.bak"), StandardCopyOption.REPLACE_EXISTING);
            Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
            plugin.getLogger().info("Added " + group + " above default in TAB's sorting list.");
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not update TAB's sorting list: " + e.getMessage());
            return false;
        }
    }

    private static int indexOf(List<String> entries, String group) {
        for (int i = 0; i < entries.size(); i++) {
            for (String name : entries.get(i).split("\\|")) {
                if (name.trim().equalsIgnoreCase(group)) return i;
            }
        }
        return -1;
    }
}
