package net.rose.customplugin.feature.rank;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.rose.customplugin.feature.settings.AnonMode;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Nametags in any hex color or gradient, for the groups under {@code nametags.groups} in ranks.yml. TAB hides the normal
 * tag and a text display rides the player instead. Everyone else keeps the normal tag, and so do players in Anon Mode,
 * so that the disguise works exactly as before.
 */
public final class GradientNametags implements Listener {

    private static final long UPDATE_TICKS = 2L;
    private static final byte SNEAKING_OPACITY = 96;

    /** One player's text display and who has been shown it. */
    private static final class Tag {
        private final TextDisplay display;
        private final Set<UUID> viewers = new HashSet<>();

        private Tag(TextDisplay display) {
            this.display = display;
        }
    }

    private final JavaPlugin plugin;
    private final AnonMode anonMode;
    private final Map<UUID, Tag> tags = new HashMap<>();
    /** Players whose normal nametag we hid. */
    private final Set<UUID> hidden = new HashSet<>();
    private final Set<String> badFormats = new HashSet<>();

    public GradientNametags(JavaPlugin plugin, AnonMode anonMode) {
        this.plugin = plugin;
        this.anonMode = anonMode;
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            try {
                update();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                plugin.getLogger().log(Level.WARNING, "Gradient nametags failed and are turned off.", e);
                task.cancel();
                shutdown();
            }
        }, 20L, UPDATE_TICKS);
    }

    private void update() throws ReflectiveOperationException {
        ConfigurationSection groups = plugin.getConfig().getConfigurationSection("nametags.groups");
        if (groups == null && tags.isEmpty() && hidden.isEmpty()) return;
        Tab tab = Tab.find();
        if (tab == null) {
            removeAll(); // without TAB the normal tag can't be hidden, and there would be two
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            Object tabPlayer = tab.player(id);
            ConfigurationSection format = tabPlayer == null || groups == null || anonMode.isAnon(id)
                    ? null : section(groups, tab.group(tabPlayer));
            if (format == null) {
                remove(id);
                if (hidden.remove(id) && tabPlayer != null) tab.show(tabPlayer);
                continue;
            }
            if (!tab.isHidden(tabPlayer)) tab.hide(tabPlayer); // also after /tab reload
            hidden.add(id);
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR || player.isInvisible()
                    || player.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
                remove(id);
                continue;
            }
            show(player, text(player, format, tab.prefix(tabPlayer)));
        }
    }

    private void show(Player player, Component text) {
        Tag tag = tags.get(player.getUniqueId());
        if (tag == null || !tag.display.isValid() || !player.getPassengers().contains(tag.display)) {
            remove(player.getUniqueId());
            tag = new Tag(spawn(player));
            tags.put(player.getUniqueId(), tag);
        }
        TextDisplay display = tag.display;
        if (!text.equals(display.text())) display.text(text);
        float height = (float) plugin.getConfig().getDouble("nametags.height", 0.3);
        if (display.getTransformation().getTranslation().y() != height) {
            display.setTransformation(new Transformation(new Vector3f(0, height, 0), new AxisAngle4f(),
                    new Vector3f(1, 1, 1), new AxisAngle4f()));
        }
        // Seen through blocks, like a normal nametag, except while crouching.
        boolean seeThrough = !player.isSneaking();
        if (display.isSeeThrough() != seeThrough) display.setSeeThrough(seeThrough);
        byte opacity = player.isSneaking() ? SNEAKING_OPACITY : (byte) -1;
        if (display.getTextOpacity() != opacity) display.setTextOpacity(opacity);

        // Each viewer is added by hand, so nobody sees the tag of someone hidden from them.
        boolean seeOwn = plugin.getConfig().getBoolean("nametags.see-own", true);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            boolean may = viewer.equals(player) ? seeOwn : viewer.canSee(player);
            if (may && tag.viewers.add(viewer.getUniqueId())) viewer.showEntity(plugin, display);
            else if (!may && tag.viewers.remove(viewer.getUniqueId())) viewer.hideEntity(plugin, display);
        }
    }

    private TextDisplay spawn(Player player) {
        TextDisplay display = player.getWorld().spawn(player.getLocation(), TextDisplay.class, made -> {
            made.setPersistent(false);
            made.setVisibleByDefault(false);
            made.setBillboard(Display.Billboard.CENTER);
            made.setDefaultBackground(true);
            made.setLineWidth(1000);
        });
        player.addPassenger(display);
        return display;
    }

    private Component text(Player player, ConfigurationSection format, String tabPrefix) {
        String prefix = format.getString("prefix");
        Component start = prefix != null ? mini(prefix, player)
                : LegacyComponentSerializer.builder().character('&').hexColors().build()
                        .deserialize(tabPrefix.replace('§', '&'));
        return Component.empty().append(start).append(mini(format.getString("name", "<white><player>"), player));
    }

    private Component mini(String format, Player player) {
        try {
            return MiniMessage.miniMessage().deserialize(format, Placeholder.unparsed("player", player.getName()));
        } catch (RuntimeException e) {
            if (badFormats.add(format)) plugin.getLogger().warning("Bad nametag format: " + format);
            return Component.text(player.getName());
        }
    }

    private static ConfigurationSection section(ConfigurationSection groups, String group) {
        for (String key : groups.getKeys(false)) {
            if (key.equalsIgnoreCase(group)) return groups.getConfigurationSection(key);
        }
        return null;
    }

    private void remove(UUID id) {
        Tag tag = tags.remove(id);
        if (tag != null) tag.display.remove();
    }

    private void removeAll() {
        for (UUID id : new ArrayList<>(tags.keySet())) remove(id);
    }

    /** Removes the displays and gives the normal nametags back. */
    public void shutdown() {
        removeAll();
        try {
            Tab tab = Tab.find();
            for (UUID id : hidden) {
                Object tabPlayer = tab == null ? null : tab.player(id);
                if (tabPlayer != null) tab.show(tabPlayer);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            plugin.getLogger().log(Level.WARNING, "Could not give nametags back to TAB.", e);
        }
        hidden.clear();
    }

    /** Taken off before changing world; the next update puts a new one on. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getFrom().getWorld() != event.getTo().getWorld()) remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        remove(id);
        hidden.remove(id);
        tags.values().forEach(tag -> tag.viewers.remove(id));
    }

    /** TAB's API through reflection. Looked up every time, because /tab reload replaces the objects. */
    private record Tab(Object api, Object manager, Class<?> apiClass, Class<?> managerClass, Class<?> playerClass) {

        static Tab find() throws ReflectiveOperationException {
            org.bukkit.plugin.Plugin plugin = Bukkit.getPluginManager().getPlugin("TAB");
            if (plugin == null || !plugin.isEnabled()) return null;
            ClassLoader loader = plugin.getClass().getClassLoader();
            Class<?> apiClass = loader.loadClass("me.neznamy.tab.api.TabAPI");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            Method getter = apiClass.getMethod("getNameTagManager");
            Object manager = getter.invoke(api);
            if (manager == null) return null;
            return new Tab(api, manager, apiClass, getter.getReturnType(),
                    loader.loadClass("me.neznamy.tab.api.TabPlayer"));
        }

        Object player(UUID id) throws ReflectiveOperationException {
            return apiClass.getMethod("getPlayer", UUID.class).invoke(api, id);
        }

        String group(Object player) throws ReflectiveOperationException {
            return (String) playerClass.getMethod("getGroup").invoke(player);
        }

        String prefix(Object player) throws ReflectiveOperationException {
            return (String) call("getOriginalReplacedPrefix", player);
        }

        boolean isHidden(Object player) throws ReflectiveOperationException {
            return (Boolean) call("hasHiddenNameTag", player);
        }

        void hide(Object player) throws ReflectiveOperationException {
            call("hideNameTag", player);
        }

        void show(Object player) throws ReflectiveOperationException {
            call("showNameTag", player);
        }

        private Object call(String name, Object player) throws ReflectiveOperationException {
            return managerClass.getMethod(name, playerClass).invoke(manager, player);
        }
    }
}
