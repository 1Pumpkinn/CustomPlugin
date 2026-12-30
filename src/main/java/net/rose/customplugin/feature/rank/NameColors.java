package net.rose.customplugin.feature.rank;

import net.rose.customplugin.api.glow.GlowTeams;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * The name above a head can only be one of Minecraft's 16 colors. TAB takes it from the last color in the tagprefix,
 * rounding a hex color to whichever of the 16 is nearest (a purple prefix can give a red name). This adds the color set
 * in {@code name-colors.<group>} (ranks.yml) to the end of the TAB tagprefix. The LuckPerms prefix, chat and tab list
 * are not touched. TAB is used through reflection, so there is no build dependency.
 */
public final class NameColors {

    private static final long REFRESH_TICKS = 40L;
    private static final String CODES = "0123456789abcdef";
    private static final String[] NAMES = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};

    private final JavaPlugin plugin;
    private final GlowTeams glowTeams;
    /** Players whose tagprefix we changed, so it can be given back. */
    private final Set<UUID> changed = new HashSet<>();
    /** Bad config values already warned about. */
    private final Set<String> warned = new HashSet<>();

    public NameColors(JavaPlugin plugin, GlowTeams glowTeams) {
        this.plugin = plugin;
        this.glowTeams = glowTeams;
    }

    /** Repeats, so that rank changes, /tab reload and /customplugin reload are all picked up. */
    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            try {
                refresh();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                plugin.getLogger().log(Level.WARNING, "Calling TAB failed, so name-colors is turned off.", e);
                task.cancel();
            }
        }, REFRESH_TICKS, REFRESH_TICKS);
    }

    private void refresh() throws ReflectiveOperationException {
        ConfigurationSection colors = plugin.getConfig().getConfigurationSection("name-colors");
        if (colors == null && changed.isEmpty()) return;
        org.bukkit.plugin.Plugin tab = Bukkit.getPluginManager().getPlugin("TAB");
        if (tab == null || !tab.isEnabled()) return;

        // Looked up every time: /tab reload replaces these objects.
        ClassLoader loader = tab.getClass().getClassLoader();
        Class<?> apiClass = loader.loadClass("me.neznamy.tab.api.TabAPI");
        Class<?> playerClass = loader.loadClass("me.neznamy.tab.api.TabPlayer");
        Object api = apiClass.getMethod("getInstance").invoke(null);
        Method managerGetter = apiClass.getMethod("getNameTagManager");
        Object manager = managerGetter.invoke(api);
        if (manager == null) return; // nametags are off in TAB

        Class<?> managerClass = managerGetter.getReturnType();
        Method getPlayer = apiClass.getMethod("getPlayer", UUID.class);
        Method getGroup = playerClass.getMethod("getGroup");
        Method getRaw = managerClass.getMethod("getOriginalRawPrefix", playerClass);
        Method getCustom = managerClass.getMethod("getCustomPrefix", playerClass);
        Method setPrefix = managerClass.getMethod("setPrefix", playerClass, String.class);

        changed.removeIf(id -> Bukkit.getPlayer(id) == null);
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (glowTeams.isTabColored(id)) continue; // a glow color wins while it lasts
            Object tabPlayer = getPlayer.invoke(api, id);
            if (tabPlayer == null) continue;

            Character code = colors == null ? null : codeFor(colors, (String) getGroup.invoke(tabPlayer));
            if (code == null) {
                if (changed.remove(id)) setPrefix.invoke(manager, tabPlayer, (Object) null);
                continue;
            }
            String raw = (String) getRaw.invoke(manager, tabPlayer);
            String wanted = (raw == null ? "" : raw) + "&" + code;
            if (!wanted.equals(getCustom.invoke(manager, tabPlayer))) setPrefix.invoke(manager, tabPlayer, wanted);
            changed.add(id);
        }
    }

    /** The color code set for a group, or null to leave TAB alone. */
    private Character codeFor(ConfigurationSection colors, String group) {
        for (String key : colors.getKeys(false)) {
            if (!key.equalsIgnoreCase(group)) continue;
            String value = String.valueOf(colors.get(key));
            Character code = parse(value);
            if (code == null && warned.add(key + "=" + value)) {
                plugin.getLogger().warning("name-colors." + key + ": \"" + value + "\" is not one of the 16 colors. "
                        + "Use a name like dark_purple or a code like &5 (hex can't color a name above a head).");
            }
            return code;
        }
        return null;
    }

    /** Accepts {@code dark_purple}, {@code &5}, {@code §5} or {@code 5}. */
    static Character parse(String value) {
        String text = value.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (text.length() == 2 && (text.charAt(0) == '&' || text.charAt(0) == '§')) text = text.substring(1);
        if (text.length() == 1) return CODES.indexOf(text.charAt(0)) >= 0 ? text.charAt(0) : null;
        for (int i = 0; i < NAMES.length; i++) {
            if (NAMES[i].equals(text)) return CODES.charAt(i);
        }
        return null;
    }
}
