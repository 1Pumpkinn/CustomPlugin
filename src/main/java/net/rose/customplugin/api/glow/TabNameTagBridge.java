package net.rose.customplugin.api.glow;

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
 * TAB controls nametag teams, so the glow color is appended to the player's TAB prefix instead. Uses reflection
 * (no dependency) and disables itself if TAB's API differs.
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
    /** Prefix set before the glow (null if none). */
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

    /** Returns null if TAB nametags aren't usable. */
    static TabNameTagBridge connect(JavaPlugin plugin) {
        try {
            Plugin tab = plugin.getServer().getPluginManager().getPlugin("TAB");
            if (tab == null) return null;
            Class<?> apiClass = tab.getClass().getClassLoader().loadClass("me.neznamy.tab.api.TabAPI");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Object manager = apiClass.getMethod("getNameTagManager").invoke(api);
            if (manager == null) return null; // nametags off, TAB leaves teams alone
            return new TabNameTagBridge(plugin, api, manager, apiClass.getMethod("getPlayer", UUID.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            plugin.getLogger().log(Level.WARNING, "TAB is installed but its API could not be used, so glow colors "
                    + "on players may be overridden by TAB's team colors.", e);
            return null;
        }
    }

    /** Sets the glow color until {@link #clearGlowColor}. */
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

    /** Restores the prefix. */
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

    /** Finds a public method on public types. */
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
