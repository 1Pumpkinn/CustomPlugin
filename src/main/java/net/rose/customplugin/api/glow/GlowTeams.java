package net.rose.customplugin.api.glow;

import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customplugin.api.weapon.WeaponContext;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Handles all colored glows. Color comes from the scoreboard team, and an entity has only one, so weapons make
 * timed claims here; the highest priority wins and the old team is restored after.
 *
 * <p>Rank plugins move players between teams, so membership is re-asserted and resent. With TAB, the color is set
 * through TAB ({@link TabNameTagBridge}).
 */
public final class GlowTeams implements Listener {

    private static final String TEAM_PREFIX = "cp_glow_";
    private static final int REFRESH_TICKS = 2;
    private static final int RESEND_TEAM_TICKS = 10;

    /** A glowing entity and its claims. */
    private static final class GlowedEntity {
        private final String scoreboardEntry;
        private final String teamBeforeGlow;
        private final Map<GlowSource, Integer> claimExpiryTicks = new EnumMap<>(GlowSource.class);
        /** When our Glowing effect ends. */
        private int effectEndsAtTick;
        private int teamLastSentAtTick;
        private final boolean isPlayer;
        /** Color set via TAB, or null. */
        private NamedTextColor tabColor;

        private GlowedEntity(String scoreboardEntry, String teamBeforeGlow, boolean isPlayer) {
            this.scoreboardEntry = scoreboardEntry;
            this.teamBeforeGlow = teamBeforeGlow;
            this.isPlayer = isPlayer;
        }
    }

    private final JavaPlugin plugin;
    private final Scoreboard scoreboard;
    private final BukkitTask refreshTask;
    private final Map<NamedTextColor, Team> glowTeamsByColor = new HashMap<>();
    private final Map<UUID, GlowedEntity> glowedEntities = new HashMap<>();
    private TabNameTagBridge tabBridge;
    private boolean tabBridgeUnavailable;

    /** Created at startup and shared via {@link WeaponContext#glow()}. */
    public GlowTeams(JavaPlugin plugin) {
        this.plugin = plugin;
        this.scoreboard = plugin.getServer().getScoreboardManager().getMainScoreboard();
        // remove teams left by a crash
        for (Team team : new ArrayList<>(scoreboard.getTeams())) {
            if (isGlowTeam(team)) team.unregister();
        }
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refreshAllGlows, REFRESH_TICKS, REFRESH_TICKS);
    }

    /** Glows for {@code ticks}; never shortens a longer glow. */
    public void showGlow(LivingEntity target, GlowSource source, int ticks) {
        int now = Bukkit.getCurrentTick();
        GlowedEntity glowed = glowedEntities.computeIfAbsent(target.getUniqueId(), id -> {
            String entry = scoreboardEntryOf(target);
            Team previous = scoreboard.getEntryTeam(entry);
            return new GlowedEntity(entry, previous == null || isGlowTeam(previous) ? null : previous.getName(), target instanceof Player);
        });
        glowed.claimExpiryTicks.put(source, now + ticks);

        PotionEffect current = target.getPotionEffect(PotionEffectType.GLOWING);
        boolean longerGlowAlreadyOn = current != null && (current.isInfinite() || current.getDuration() >= ticks);
        if (!longerGlowAlreadyOn) {
            // icon shows why you glow
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, false, false, true));
            glowed.effectEndsAtTick = now + ticks;
        }
        syncTeam(target.getUniqueId(), glowed, now);
    }

    /** Ends one source's glow. */
    public void stopGlow(UUID entityId, GlowSource source) {
        GlowedEntity glowed = glowedEntities.get(entityId);
        if (glowed == null) return;
        glowed.claimExpiryTicks.remove(source);
        syncTeam(entityId, glowed, Bukkit.getCurrentTick());
    }

    /** Ends all glows. */
    public void stopAllGlows(UUID entityId) {
        GlowedEntity glowed = glowedEntities.get(entityId);
        if (glowed == null) return;
        glowed.claimExpiryTicks.clear();
        syncTeam(entityId, glowed, Bukkit.getCurrentTick());
    }

    /** True while a glow color is being shown through the player's TAB tagprefix. */
    public boolean isTabColored(UUID entityId) {
        GlowedEntity glowed = glowedEntities.get(entityId);
        return glowed != null && glowed.tabColor != null;
    }

    private void refreshAllGlows() {
        int now = Bukkit.getCurrentTick();
        for (Map.Entry<UUID, GlowedEntity> entry : new ArrayList<>(glowedEntities.entrySet())) {
            syncTeam(entry.getKey(), entry.getValue(), now);
        }
    }

    /** Expires claims and updates the team. */
    private void syncTeam(UUID entityId, GlowedEntity glowed, int now) {
        Iterator<Integer> expiries = glowed.claimExpiryTicks.values().iterator();
        while (expiries.hasNext()) {
            if (expiries.next() <= now) expiries.remove();
        }

        if (glowed.claimExpiryTicks.isEmpty()) {
            glowedEntities.remove(entityId);
            releaseTabColor(entityId, glowed);
            restoreTeamBeforeGlow(glowed);
            removeOurGlowEffect(entityId, glowed, now);
            return;
        }

        GlowSource strongest = Collections.max(glowed.claimExpiryTicks.keySet());
        Team glowTeam = glowTeamFor(strongest.color());
        String entry = glowed.scoreboardEntry;
        if (!glowTeam.hasEntry(entry)) {
            glowTeam.addEntry(entry); // also removes from other teams
            glowed.teamLastSentAtTick = now;
        } else if (now - glowed.teamLastSentAtTick >= RESEND_TEAM_TICKS) {
            glowTeam.removeEntry(entry);
            glowTeam.addEntry(entry);
            glowed.teamLastSentAtTick = now;
        }
        applyTabColor(entityId, glowed, strongest.color());
    }

    private void applyTabColor(UUID entityId, GlowedEntity glowed, NamedTextColor color) {
        if (!glowed.isPlayer || color.equals(glowed.tabColor)) return;
        TabNameTagBridge bridge = tabBridge();
        if (bridge == null) return;
        bridge.setGlowColor(entityId, color);
        glowed.tabColor = color;
    }

    private void releaseTabColor(UUID entityId, GlowedEntity glowed) {
        if (glowed.tabColor == null) return;
        TabNameTagBridge bridge = tabBridge();
        if (bridge != null) bridge.clearGlowColor(entityId);
        glowed.tabColor = null;
    }

    /** TAB bridge, or null (TAB loads after us). */
    private TabNameTagBridge tabBridge() {
        if (tabBridge != null || tabBridgeUnavailable) return tabBridge;
        if (!plugin.getServer().getPluginManager().isPluginEnabled("TAB")) return null;
        tabBridge = TabNameTagBridge.connect(plugin);
        tabBridgeUnavailable = tabBridge == null;
        return tabBridge;
    }

    private void restoreTeamBeforeGlow(GlowedEntity glowed) {
        Team current = scoreboard.getEntryTeam(glowed.scoreboardEntry);
        if (current == null || !isGlowTeam(current)) return;

        current.removeEntry(glowed.scoreboardEntry);
        if (glowed.teamBeforeGlow == null) return;
        Team previous = scoreboard.getTeam(glowed.teamBeforeGlow);
        if (previous != null) previous.addEntry(glowed.scoreboardEntry);
    }

    /** Removes our Glowing, not a longer one. */
    private void removeOurGlowEffect(UUID entityId, GlowedEntity glowed, int now) {
        if (!(plugin.getServer().getEntity(entityId) instanceof LivingEntity entity)) return;
        PotionEffect effect = entity.getPotionEffect(PotionEffectType.GLOWING);
        if (effect != null && !effect.isInfinite() && effect.getDuration() <= glowed.effectEndsAtTick - now + 2) {
            entity.removePotionEffect(PotionEffectType.GLOWING);
        }
    }

    private Team glowTeamFor(NamedTextColor color) {
        return glowTeamsByColor.computeIfAbsent(color, c -> {
            Team team = scoreboard.registerNewTeam(TEAM_PREFIX + NamedTextColor.NAMES.key(c));
            team.color(c);
            return team;
        });
    }

    private static boolean isGlowTeam(Team team) {
        return team.getName().startsWith(TEAM_PREFIX);
    }

    /** Player name or entity UUID. */
    private static String scoreboardEntryOf(LivingEntity entity) {
        return entity instanceof Player player ? player.getName() : entity.getUniqueId().toString();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stopAllGlows(event.getPlayer().getUniqueId()); // teams are saved by name, don't leave entries
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        stopAllGlows(event.getEntity().getUniqueId());
    }

    /** Restores teams on shutdown. */
    public void shutdown() {
        refreshTask.cancel();
        for (UUID id : new ArrayList<>(glowedEntities.keySet())) stopAllGlows(id);
        for (Team team : glowTeamsByColor.values()) {
            try {
                team.unregister();
            } catch (IllegalStateException ignored) {
                // already gone
            }
        }
        glowTeamsByColor.clear();
    }
}
