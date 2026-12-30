package net.rose.customplugin.feature.rules;

import net.rose.customplugin.util.AsyncFiles;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The rules text (rules.yml) and who has agreed to it (rules-accepted.yml). */
public final class RulesStore {

    /** The text of the rules dialog, with colour codes as typed. */
    public record Rules(String title, String body, String agreeButton) {
    }

    private final JavaPlugin plugin;
    private final File rulesFile;
    private final File acceptedFile;
    private final Set<UUID> accepted = new HashSet<>();
    private Rules rules;

    public RulesStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.rulesFile = new File(plugin.getDataFolder(), "rules.yml");
        this.acceptedFile = new File(plugin.getDataFolder(), "rules-accepted.yml");
        reload();
        loadAccepted();
    }

    public Rules rules() {
        return rules;
    }

    public void reload() {
        if (!rulesFile.exists()) plugin.saveResource("rules.yml", false);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(rulesFile);
        rules = new Rules(
                yaml.getString("title", "Server Rules"),
                String.join("\n", yaml.getStringList("lines")),
                yaml.getString("agree-button", "I Agree"));
    }

    public void save(Rules updated) {
        rules = updated;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(rulesFile); // keeps the comments
        yaml.set("title", updated.title());
        yaml.set("agree-button", updated.agreeButton());
        yaml.set("lines", Arrays.asList(updated.body().split("\n", -1)));
        AsyncFiles.write(plugin, rulesFile, yaml.saveToString());
    }

    public boolean hasAccepted(UUID player) {
        return accepted.contains(player);
    }

    public void accept(UUID player) {
        if (accepted.add(player)) saveAccepted();
    }

    public boolean forget(UUID player) {
        boolean removed = accepted.remove(player);
        if (removed) saveAccepted();
        return removed;
    }

    public void forgetAll() {
        accepted.clear();
        saveAccepted();
    }

    private void loadAccepted() {
        for (String id : YamlConfiguration.loadConfiguration(acceptedFile).getStringList("accepted")) {
            try {
                accepted.add(UUID.fromString(id));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Bad id in rules-accepted.yml: " + id);
            }
        }
    }

    private void saveAccepted() {
        YamlConfiguration yaml = new YamlConfiguration();
        List<String> ids = accepted.stream().map(UUID::toString).sorted().toList();
        yaml.set("accepted", ids);
        AsyncFiles.write(plugin, acceptedFile, yaml.saveToString());
    }
}
