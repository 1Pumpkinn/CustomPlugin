package net.rose.customPlugin.api.glow;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Glow colors for players on a server that runs the TAB plugin. TAB owns the nametag teams of every player, blocks
 * other plugins' team packets, and takes the glow color from the last color code of the player's nametag prefix.
 * So instead of fighting it with scoreboard teams, the glow color is added to the end of the player's TAB prefix
 * while the glow lasts, and the prefix is put back afterwards.
 *
 * <p>TAB is reached by reflection, so the plugin neither needs TAB to compile nor to be installed. If anything about
 * TAB's API is not as expected, the bridge turns itself off with one warning and the normal glow teams are used.
 */
final class TabNameTagBridge {

    private static final Map<NamedTextColor, Character> LEGACY_CODES = Map.ofEntries(
            Map.entry(NamedTextColor.BLACK, '0'),
            Map.entry(NamedTextColor.DARK_BLUE, '1'),
            Map.entry(NamedTextColor.DARK_GREEN, '2'),
            Map.entry(NamedTextColor.DARK_AQUA, '3'),
            Map.entry(NamedTextColor.DARK_RED, '4'),
            Map.entry(NamedTextColor.DARK_PURPLE, '5'),
            Map.entry(NamedTextColor.GOLD, '6'),
            Map.entry(NamedTextColor.GRAY, '7'),
            Map.entry(NamedTextColor.DARK_GRAY, '8'),
            Map.entry(NamedTextColor.BLUE, '9'),
            Map.entry(NamedTextColor.GREEN, 'a'),
            Map.entry(NamedTextColor.AQUA, 'b'),
            Map.entry(NamedTextColor.RED, 'c'),
            Map.entry(NamedTextColor.LIGHT_PURPLE, 'd'),
            Map.entry(NamedTextColor.YELLOW, 'e'),
            Map.entry(NamedTextColor.WHITE, 'f'));

    private final JavaPlugin plugin;
    private final Object tabApi;
    private final Object nameTagManager;
    private final Method getPlayer;
    private final Method setPrefix;
    private final Method getCustomPrefix;
    private final Method getOriginalRawPrefix;
    /** The prefix a player had set through TAB's API before the glow (null: none), so it can be put back. */
    private final Map<UUID, String> customPrefixBeforeGlow = new HashMap<>();
    private boolean broken;

    private TabNameTagBridge(JavaPlugin plugin, Object tabApi, Object nameTagManager, Method getPlayer) throws NoSuchMethodException {
        this.plugin = plugin;
        this.tabApi = tabApi;
        this.nameTagManager = nameTagManager;
        this.getPlayer = getPlayer;
        this.setPrefix = publicMethod(nameTagManager, "setPrefix", 2);
        this.getCustomPrefix = publicMethod(nameTagManager, "getCustomPrefix", 1);
        this.getOriginalRawPrefix = publicMethod(nameTagManager, "getOriginalRawPrefix", 1);
    }

    /** Connects to TAB's nametag feature, or returns null when TAB or its nametag feature is not usable. */
    static TabNameTagBridge connect(JavaPlugin plugin) {
        try {
            Plugin tab = plugin.getServer().getPluginManager().getPlugin("TAB");
            if (tab == null) return null;
            Class<?> apiClass = tab.getClass().getClassLoader().loadClass("me.neznamy.tab.api.TabAPI");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Object manager = apiClass.getMethod("getNameTagManager").invoke(api);
            if (manager == null) return null; // TAB's nametag feature is turned off, so TAB does not touch teams
            return new TabNameTagBridge(plugin, api, manager, apiClass.getMethod("getPlayer", UUID.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            plugin.getLogger().log(Level.WARNING, "TAB is installed but its API could not be used, so glow colors "
                    + "on players may be overridden by TAB's team colors.", e);
            return null;
        }
    }

    /** Makes the player's TAB nametag (and so their glow) end in this color until {@link #clearGlowColor} is called. */
    void setGlowColor(UUID playerId, NamedTextColor color) {
        if (broken) return;
        try {
            Object tabPlayer = getPlayer.invoke(tabApi, playerId);
            if (tabPlayer == null) return;
            if (!customPrefixBeforeGlow.containsKey(playerId)) {
                customPrefixBeforeGlow.put(playerId, (String) getCustomPrefix.invoke(nameTagManager, tabPlayer));
            }
            String prefix = customPrefixBeforeGlow.get(playerId);
            if (prefix == null) prefix = (String) getOriginalRawPrefix.invoke(nameTagManager, tabPlayer);
            char code = LEGACY_CODES.getOrDefault(color, 'f');
            setPrefix.invoke(nameTagManager, tabPlayer, (prefix == null ? "" : prefix) + "&" + code);
        } catch (ReflectiveOperationException | RuntimeException e) {
            giveUp(e);
        }
    }

    /** Puts the player's TAB prefix back the way it was before the glow. */
    void clearGlowColor(UUID playerId) {
        if (!customPrefixBeforeGlow.containsKey(playerId)) return;
        String prefixBeforeGlow = customPrefixBeforeGlow.remove(playerId);
        if (broken) return;
        try {
            Object tabPlayer = getPlayer.invoke(tabApi, playerId);
            if (tabPlayer != null) setPrefix.invoke(nameTagManager, tabPlayer, prefixBeforeGlow);
        } catch (ReflectiveOperationException | RuntimeException e) {
            giveUp(e);
        }
    }

    private void giveUp(Exception e) {
        broken = true;
        plugin.getLogger().log(Level.WARNING, "Calling TAB failed, so glow colors on players are left to the normal glow teams.", e);
    }

    /** A public method of the object's public API types (its interfaces and public classes), so invoking it is allowed. */
    private static Method publicMethod(Object target, String name, int parameterCount) throws NoSuchMethodException {
        Deque<Class<?>> pending = new ArrayDeque<>();
        Set<Class<?>> seen = new HashSet<>();
        pending.add(target.getClass());
        while (!pending.isEmpty()) {
            Class<?> type = pending.poll();
            if (!seen.add(type)) continue;
            if (Modifier.isPublic(type.getModifiers())) {
                for (Method method : type.getMethods()) {
                    if (method.getName().equals(name) && method.getParameterCount() == parameterCount) return method;
                }
            }
            if (type.getSuperclass() != null) pending.add(type.getSuperclass());
            pending.addAll(Arrays.asList(type.getInterfaces()));
        }
        throw new NoSuchMethodException(name);
    }
}
