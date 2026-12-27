package net.rose.customPlugin.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import net.rose.customPlugin.util.ConfigFiles;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * /customplugin reload - re-reads the config files (config.yml, weapons.yml, events.yml...). Weapon tiers, points and prices are read from the config whenever they
 * are used, so they apply straight away, and every weapon that already exists (carried, in ender chests, dropped or
 * in loaded containers) is brought up to date at the same time. Shop and weapon points menus that are open are closed
 * so they do not show the old numbers. (Resource pack and dropped-item beacon settings: use /weaponpack reload or
 * restart.)
 *
 * <p>/customplugin reset - puts the default settings back, either everything or one section. Always asks for
 * "confirm" first, and the current files are copied to a config-backup-&lt;time&gt; folder before they are changed. The
 * {@code resource-pack} section is never reset: "reset all" keeps it as it is.
 */
public final class ReloadCommand implements CommandExecutor, TabCompleter {

    /** The sections that can be reset on their own (each lives in its own file, see ConfigFiles). */
    private static final List<String> SECTIONS = List.of(
            "weapons", "weapon-limit", "shop", "dropped-item-beacon", "advent", "events", "contracts", "bounty", "crates");

    /** Never reset, not even by "reset all": setting up the pack host again is a chore. */
    private static final String KEPT_SECTION = "resource-pack";

    private final JavaPlugin plugin;
    private final Runnable installWeaponDefaults;
    private final Consumer<IntConsumer> refreshWeapons;

    /**
     * @param installWeaponDefaults writes the weapons' own tier, price and points into weapons.yml wherever it has none
     * @param refreshWeapons brings every existing weapon up to date, then reports how many stacks it changed */
    public ReloadCommand(JavaPlugin plugin, Runnable installWeaponDefaults, Consumer<IntConsumer> refreshWeapons) {
        this.plugin = plugin;
        this.installWeaponDefaults = installWeaponDefaults;
        this.refreshWeapons = refreshWeapons;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length >= 1 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (action.equals("reload")) {
            plugin.reloadConfig();
            installWeaponDefaults.run();
            applyToServer(updated -> send(sender,
                    "Config files reloaded: weapon tiers, points and prices are live" + updatedNote(updated) + ".",
                    NamedTextColor.GREEN));
        } else if (action.equals("reset")) {
            reset(sender, label, args);
        } else {
            send(sender, "Usage: /" + label + " reload  |  /" + label + " reset <all|section> confirm", NamedTextColor.YELLOW);
        }
        return true;
    }

    private void reset(CommandSender sender, String label, String[] args) {
        String target = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "";
        boolean confirmed = args.length >= 3 && args[2].equalsIgnoreCase("confirm");

        // "/customplugin reset confirm" is the same as "reset all confirm".
        if (target.equals("confirm")) {
            target = "all";
            confirmed = true;
        }
        if (!target.equals("all") && !SECTIONS.contains(target)) {
            send(sender, "Usage: /" + label + " reset <all|" + String.join("|", SECTIONS) + "> confirm", NamedTextColor.YELLOW);
            return;
        }
        if (!confirmed) {
            send(sender, "This puts the default " + (target.equals("all") ? "config files" : "'" + target + "' settings")
                    + " back (your current file is backed up first). Run /" + label + " reset " + target
                    + " confirm to do it.", NamedTextColor.YELLOW);
            return;
        }

        File backup;
        try {
            backup = ConfigFiles.backup(plugin);
        } catch (IOException e) {
            send(sender, "Could not back up the config files, nothing was changed: " + e.getMessage(), NamedTextColor.RED);
            return;
        }

        if (target.equals("all")) {
            Map<String, Object> pack = keptValues();
            ConfigFiles.installAll(plugin);
            plugin.reloadConfig();
            for (Map.Entry<String, Object> entry : pack.entrySet()) {
                plugin.getConfig().set(KEPT_SECTION + "." + entry.getKey(), entry.getValue());
            }
            plugin.saveConfig();
        } else if (!resetSection(target)) {
            send(sender, "Could not read the default config from the plugin jar, nothing was changed.", NamedTextColor.RED);
            return;
        }
        installWeaponDefaults.run();
        String what = target.equals("all") ? "The config files are" : "'" + target + "' is";
        applyToServer(updated -> send(sender, what + " back to the defaults (old one saved as "
                + backup.getName() + "). Settings are live now" + updatedNote(updated) + ".", NamedTextColor.GREEN));
    }

    /** The current resource-pack settings, to put back after the rest of the config is reset. */
    private Map<String, Object> keptValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection(KEPT_SECTION);
        if (section == null) return values;
        for (String key : section.getKeys(true)) {
            if (!section.isConfigurationSection(key)) values.put(key, section.get(key));
        }
        return values;
    }

    /** Makes a config change show everywhere: open plugin menus are closed and every existing weapon is refreshed. */
    private void applyToServer(IntConsumer done) {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder(false);
            if (holder == null || !holder.getClass().getName().startsWith("net.rose.customPlugin.")) continue;
            player.closeInventory();
            player.sendMessage(Component.text("The weapon settings changed: open the menu again to see them.",
                    NamedTextColor.YELLOW));
        }
        refreshWeapons.accept(done);
    }

    private static String updatedNote(int updated) {
        return updated == 0 ? "" : ", " + updated + (updated == 1 ? " existing weapon" : " existing weapons") + " updated";
    }

    /** Puts one section back to the jar's defaults: its default values are written and anything extra is removed. */
    private boolean resetSection(String section) {
        YamlConfiguration defaults = ConfigFiles.jarDefaults(plugin);
        ConfigurationSection defaultSection = defaults.getConfigurationSection(section);
        // The weapons' own defaults live in code, so weapons.yml in the jar has no weapons section (they are written back
        // right after the reset).
        if (defaultSection == null && section.equals("weapons")) defaultSection = new YamlConfiguration();
        if (defaultSection == null) return false;

        FileConfiguration config = plugin.getConfig();
        ConfigurationSection current = config.getConfigurationSection(section);
        if (current != null) {
            for (String key : new ArrayList<>(current.getKeys(true))) {
                if (!current.isConfigurationSection(key) && !defaultSection.isSet(key)) current.set(key, null);
            }
        }
        for (String key : defaultSection.getKeys(true)) {
            if (!defaultSection.isConfigurationSection(key)) config.set(section + "." + key, defaultSection.get(key));
        }
        plugin.saveConfig();
        return true;
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("reload", "reset"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            options.add("all");
            options.addAll(SECTIONS);
        } else if (args.length == 3 && args[0].equalsIgnoreCase("reset")) {
            options.add("confirm");
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        options.removeIf(option -> !option.startsWith(typed));
        return options;
    }
}
