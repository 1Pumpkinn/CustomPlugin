package net.rose.customplugin.feature.crate;

import net.kyori.adventure.text.Component;
import net.rose.customplugin.util.ColorText;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * What a crate block looks like when nobody is using it: a hologram floating above it (the crate's hologram lines)
 * and a slow trickle of particles. The holograms are not saved with the world; they are made again when the server
 * starts and when a chunk with a crate loads.
 */
public final class CrateDisplay implements Listener {

    private static final double PARTICLE_RANGE = 24;

    private final JavaPlugin plugin;
    private final CrateManager crates;
    private final Map<BlockPos, UUID> holograms = new HashMap<>();
    private BukkitTask particles;

    public CrateDisplay(JavaPlugin plugin, CrateManager crates) {
        this.plugin = plugin;
        this.crates = crates;
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        crates.setDisplay(this);
        refreshAll();
        particles = Bukkit.getScheduler().runTaskTimer(plugin, this::idleParticles, 20L, 10L);
    }

    public void shutdown() {
        if (particles != null) particles.cancel();
        particles = null;
        removeAll();
    }

    /** Draws every crate's hologram again (after /crate reload, for example). */
    public void refreshAll() {
        removeAll();
        for (Crate crate : crates.all()) {
            for (BlockPos pos : crate.blocks()) spawn(crate, pos);
        }
    }

    /** Draws the holograms of one crate again (after its name or hologram lines changed). */
    public void refresh(Crate crate) {
        for (BlockPos pos : crate.blocks()) {
            remove(pos);
            spawn(crate, pos);
        }
    }

    /** Makes the hologram above a crate block, if the crate has hologram lines and the block's chunk is loaded. */
    public void spawn(Crate crate, BlockPos pos) {
        if (crate.hologram().isEmpty() || isShown(pos)) return;
        World world = Bukkit.getWorld(pos.world());
        if (world == null || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) return;

        double height = plugin.getConfig().getDouble("crates.hologram-height", 0.4);
        Location at = new Location(world, pos.x() + 0.5, pos.y() + 1.0 + height, pos.z() + 0.5);
        Component text = text(crate);
        TextDisplay made = world.spawn(at, TextDisplay.class, display -> {
            display.text(text);
            display.setBillboard(Display.Billboard.CENTER);
            display.setSeeThrough(false);
            display.setDefaultBackground(false);
            display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            display.setShadowed(true);
            display.setAlignment(TextDisplay.TextAlignment.CENTER);
            display.setPersistent(false);
            display.setInvulnerable(true);
            display.setGravity(false);
        });
        holograms.put(pos, made.getUniqueId());
    }

    /** Hides (or shows again) one crate's hologram for one player. */
    public void setHidden(Player player, BlockPos pos, boolean hidden) {
        UUID id = holograms.get(pos);
        Entity entity = id == null ? null : Bukkit.getEntity(id);
        if (entity == null) return;
        if (hidden) player.hideEntity(plugin, entity);
        else player.showEntity(plugin, entity);
    }

    public void remove(BlockPos pos) {
        UUID id = holograms.remove(pos);
        if (id == null) return;
        Entity entity = Bukkit.getEntity(id);
        if (entity != null) entity.remove();
    }

    private void removeAll() {
        for (UUID id : holograms.values()) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        holograms.clear();
    }

    private boolean isShown(BlockPos pos) {
        UUID id = holograms.get(pos);
        if (id == null) return false;
        Entity entity = Bukkit.getEntity(id);
        return entity != null && entity.isValid();
    }

    private static Component text(Crate crate) {
        Component result = Component.empty();
        List<String> lines = crate.hologram();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i)
                    .replace("{name}", crate.name())
                    .replace("{key}", crate.keyName())
                    .replace("{rewards}", String.valueOf(crate.rewards().size()));
            if (i > 0) result = result.append(Component.newline());
            result = result.append(ColorText.parse(line));
        }
        return result;
    }

    /** A chunk with crate blocks loaded: their holograms went away when it unloaded, so make them again. */
    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        World world = event.getWorld();
        int chunkX = event.getChunk().getX();
        int chunkZ = event.getChunk().getZ();
        // not inside the event itself: the chunk is still being set up
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Crate crate : crates.all()) {
                for (BlockPos pos : crate.blocks()) {
                    if (pos.world().equals(world.getName()) && (pos.x() >> 4) == chunkX && (pos.z() >> 4) == chunkZ) {
                        spawn(crate, pos);
                    }
                }
            }
        });
    }

    private void idleParticles() {
        Particle particle = particle(plugin.getConfig().getString("crates.idle-particle", "end_rod"));
        if (particle == null) return;
        for (Crate crate : crates.all()) {
            for (BlockPos pos : crate.blocks()) {
                World world = Bukkit.getWorld(pos.world());
                if (world == null || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) continue;
                Location center = pos.center();
                if (center == null || world.getNearbyPlayers(center, PARTICLE_RANGE).isEmpty()) continue;
                world.spawnParticle(particle, center.clone().add(0, 0.7, 0), 2, 0.35, 0.3, 0.35, 0.01);
            }
        }
    }

    /** The particle for a config name, or null for none (or a name this does not know). */
    private static Particle particle(String name) {
        if (name == null) return null;
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "end_rod" -> Particle.END_ROD;
            case "enchant" -> Particle.ENCHANT;
            case "flame" -> Particle.FLAME;
            case "happy_villager" -> Particle.HAPPY_VILLAGER;
            case "portal" -> Particle.PORTAL;
            case "totem" -> Particle.TOTEM_OF_UNDYING;
            default -> null; // "none"
        };
    }
}
