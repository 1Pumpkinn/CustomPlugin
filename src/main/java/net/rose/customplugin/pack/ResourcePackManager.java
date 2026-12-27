package net.rose.customPlugin.pack;

import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.logging.Level;

/**
 * Serves the resource pack bundled in the plugin jar and applies it to players when they join, so
 * the pack never has to be uploaded or linked by hand. See {@code resource-pack} in config.yml.
 */
public final class ResourcePackManager implements Listener {
    private static final UUID PACK_ID =
            UUID.nameUUIDFromBytes("customplugin:resource-pack".getBytes(StandardCharsets.UTF_8));

    private final JavaPlugin plugin;
    private final File jarFile;
    /** The hash of the pack each online player's client has successfully loaded. */
    private final Map<UUID, String> loaded = new HashMap<>();

    private ResourcePackArchive archive;
    private ResourcePackServer server;
    private ResourcePackRequest request;
    private URI url;
    private int generation; // bumped by start and stop, so an outdated build is thrown away

    public ResourcePackManager(JavaPlugin plugin, File jarFile) {
        this.plugin = plugin;
        this.jarFile = jarFile;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void start() {
        start(() -> { });
    }

    /**
     * Zips and hashes the pack off the main thread, then swaps the server over. A pack already being served stays up
     * until then. {@code whenDone} runs on the main thread, whether or not the pack ended up running.
     */
    private void start(Runnable whenDone) {
        int build = ++generation;

        FileConfiguration config = plugin.getConfig();
        if (!config.getBoolean("resource-pack.enabled", true)) {
            plugin.getLogger().info("Resource pack hosting is disabled in config.yml.");
            stop();
            whenDone.run();
            return;
        }

        String host = cleanHost(config.getString("resource-pack.host", "localhost"));
        int port = config.getInt("resource-pack.port", 8080);
        String bindAddress = config.getString("resource-pack.bind-address", "0.0.0.0");
        boolean required = config.getBoolean("resource-pack.required", false);
        String prompt = config.getString("resource-pack.prompt", "");

        if (host.isEmpty() || port < 1 || port > 65535) {
            plugin.getLogger().warning(
                    "resource-pack.host / resource-pack.port in config.yml are invalid, so"
                            + " the resource pack will not be sent.");
            stop();
            whenDone.run();
            return;
        }

        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            ResourcePackArchive built = null;
            Exception failure = null;
            try {
                built = ResourcePackArchive.fromJar(jarFile);
            } catch (Exception e) {
                failure = e;
            }
            if (!plugin.isEnabled()) return;
            ResourcePackArchive result = built;
            Exception error = failure;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (build != generation) return;
                stop();
                if (result == null) {
                    plugin.getLogger().log(Level.WARNING, "Could not build the resource pack.", error);
                } else {
                    serve(result, bindAddress, host, port, required, prompt);
                    sendToWhoeverNeedsIt(); // including anyone who joined during the build
                }
                whenDone.run();
            });
        });
    }

    private void serve(ResourcePackArchive built, String bindAddress, String host, int port, boolean required,
                       String prompt) {
        try {
            archive = built;
            server = new ResourcePackServer(bindAddress, port, archive);
            server.start();
            url = URI.create("http://" + host + ":" + port + ResourcePackServer.PATH);

            ResourcePackRequest.Builder builder =
                    ResourcePackRequest.resourcePackRequest()
                            .packs(
                                    ResourcePackInfo.resourcePackInfo()
                                            .id(PACK_ID)
                                            .uri(url)
                                            .hash(archive.sha1())
                                            .build())
                            .required(required)
                            .replace(true);
            if (prompt != null && !prompt.isBlank()) {
                builder.prompt(Component.text(prompt));
            }
            request = builder.build();

            plugin.getLogger().info(
                    "Resource pack ready: "
                            + archive.fileCount()
                            + " files, "
                            + archive.bytes().length / 1024
                            + " KB, sha1 "
                            + archive.sha1()
                            + ", download at "
                            + url);
        } catch (Exception e) {
            plugin.getLogger().log(
                    Level.WARNING,
                    "Could not start the resource pack server on port "
                            + port
                            + " - is the port already in use? The pack will not be sent.",
                    e);
            stop();
        }
    }

    public void stop() {
        generation++;
        if (server != null) {
            server.stop();
        }
        server = null;
        archive = null;
        request = null;
        url = null;
    }

    /**
     * Re-reads config.yml, rebuilds the pack, restarts the server and resends it to whoever needs it. Sending a pack
     * makes the client reload all of its resources, even for an identical pack, so players who already have this exact
     * one are left alone.
     *
     * @param done told how many players were sent the pack, once it has been rebuilt
     */
    public void reload(IntConsumer done) {
        plugin.reloadConfig();
        start(() -> done.accept(countNeeding()));
    }

    private int countNeeding() {
        if (!isRunning()) return 0;
        int count = 0;
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (!archive.sha1().equals(loaded.get(player.getUniqueId()))) count++;
        }
        return count;
    }

    private void sendToWhoeverNeedsIt() {
        if (!isRunning()) return;
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (!archive.sha1().equals(loaded.get(player.getUniqueId()))) send(player);
        }
    }

    public boolean isRunning() {
        return request != null;
    }

    public URI getUrl() {
        return url;
    }

    public String getSha1() {
        return archive == null ? null : archive.sha1();
    }

    public int getSizeBytes() {
        return archive == null ? 0 : archive.bytes().length;
    }

    public void send(Player player) {
        if (request != null) {
            player.sendResourcePacks(request);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        send(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        loaded.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        if (!PACK_ID.equals(event.getID())) {
            return;
        }
        Player player = event.getPlayer();
        if (event.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED && archive != null) {
            loaded.put(player.getUniqueId(), archive.sha1());
        } else {
            loaded.remove(player.getUniqueId());
        }
        switch (event.getStatus()) {
            case DECLINED -> player.sendMessage(Component.text(
                    "Weapons will look like plain items without the texture pack. Use /weaponpack to load it.",
                    NamedTextColor.YELLOW));
            case FAILED_DOWNLOAD, INVALID_URL -> plugin.getLogger().warning(
                    player.getName()
                            + " could not download the resource pack from "
                            + url
                            + " - check that resource-pack.host is reachable from the player"
                            + " and the port is open.");
            case FAILED_RELOAD -> plugin.getLogger().warning(
                    player.getName() + " downloaded the resource pack but it failed to load.");
            default -> { }
        }
    }

    private static String cleanHost(String raw) {
        String host = raw == null ? "" : raw.trim();
        host = host.replaceFirst("^(?i)https?://", "");
        while (host.endsWith("/")) {
            host = host.substring(0, host.length() - 1);
        }
        return host;
    }
}
