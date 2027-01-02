package net.rose.customplugin.module;

import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

/** What a module uses to hook itself into the server. */
public final class ModuleRegistrar {

    private final JavaPlugin plugin;

    public ModuleRegistrar(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public JavaPlugin plugin() {
        return plugin;
    }

    public void listen(Listener listener) {
        plugin.getServer().getPluginManager().registerEvents(listener, plugin);
    }

    /** Sets the executor of a command from plugin.yml (a command that is not declared there is skipped). */
    public void bind(String name, CommandExecutor executor) {
        PluginCommand command = plugin.getCommand(name);
        if (command != null) command.setExecutor(executor);
    }

    /** Like {@link #bind}, for an executor that also tab completes. */
    public <T extends CommandExecutor & TabCompleter> void bindWithTab(String name, T executor) {
        PluginCommand command = plugin.getCommand(name);
        if (command == null) return;
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }
}
