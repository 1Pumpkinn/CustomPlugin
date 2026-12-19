package net.rose.customPlugin.api.glow;

import net.kyori.adventure.text.format.NamedTextColor;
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
 * The one place that makes entities glow in a color. A glow takes its color from the entity's scoreboard team, and an
 * entity can only be in one team, so every weapon that glows goes through here instead of keeping a team of its own.
 * Each weapon is a {@link GlowSource} with its own fixed color (Santa Hat red, Hunter's Bow yellow, Sift Spear aqua).
 * A weapon makes a <em>claim</em> on an entity for some time; the strongest claim still running decides the color, and
 * when none are left the entity goes back to the team it was in before.
 *
 * <p>Rank plugins (LuckPerms with a prefix or tab plugin, for example) also put players in teams to color their
 * names, and they would turn the glow into the rank color. So while a claim runs, the entity is kept in the glow
 * team: put back the moment another plugin moves it out, and re-announced to the clients every
 * {@value #RESEND_TEAM_TICKS} ticks in case a plugin only changed the team on their screens. TAB blocks other
 * plugins' teams outright, so for players on a server with TAB the glow color is also set through TAB itself
 * (see {@link TabNameTagBridge}).
 */
public final class GlowTeams implements Listener {

    private static final String TEAM_PREFIX = "cp_glow_";
    private static final int REFRESH_TICKS = 2;
    private static final int RESEND_TEAM_TICKS = 10;

    private static GlowTeams instance;

    /** The shared instance, made on first use. */
    public static synchronized GlowTeams get(JavaPlugin plugin) {
        if (instance == null) instance = new GlowTeams(plugin);
        return instance;
    }

    /** Called when the plugin stops: every entity goes back to its own team and the glow teams are removed. */
    public static synchronized void shutdownAll() {
        if (instance == null) return;
        instance.shutdown();
        instance = null;
    }

    /** One glowing entity: which weapons are lighting it, until when, and where it came from. */
    private static final class GlowedEntity {
        private final String scoreboardEntry;
        private final String teamBeforeGlow;
        private final Map<GlowSource, Integer> claimExpiryTicks = new EnumMap<>(GlowSource.class);
        /** When the Glowing effect this class last applied ends. */
        private int effectEndsAtTick;
        private int teamLastSentAtTick;
        private final boolean isPlayer;
        /** The color currently set through TAB for this player, or null when TAB was not asked to. */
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

    private GlowTeams(JavaPlugin plugin) {
        this.plugin = plugin;
        this.scoreboard = plugin.getServer().getScoreboardManager().getMainScoreboard();
        // Teams left over from a crash are thrown away; their members are in no team again.
        for (Team team : new ArrayList<>(scoreboard.getTeams())) {
            if (isGlowTeam(team)) team.unregister();
        }
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, this::refreshAllGlows, REFRESH_TICKS, REFRESH_TICKS);
    }

    /**
     * Makes the target glow in the source's color for {@code ticks}. A longer Glowing that is already on the target
     * (from anywhere) is never cut short. Calling it again refreshes the claim.
     */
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
            // Particles off, icon on: a lit-up player can see why.
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, false, false, true));
            glowed.effectEndsAtTick = now + ticks;
        }
        syncTeam(target.getUniqueId(), glowed, now);
    }

    /** Ends one weapon's glow on the entity now (the Glowing effect is taken off too if it was ours and nobody else wants it). */
    public void stopGlow(UUID entityId, GlowSource source) {
        GlowedEntity glowed = glowedEntities.get(entityId);
        if (glowed == null) return;
        glowed.claimExpiryTicks.remove(source);
        syncTeam(entityId, glowed, Bukkit.getCurrentTick());
    }

    /** Ends every weapon's glow on the entity now (it died or left). */
    public void stopAllGlows(UUID entityId) {
        GlowedEntity glowed = glowedEntities.get(entityId);
        if (glowed == null) return;
        glowed.claimExpiryTicks.clear();
        syncTeam(entityId, glowed, Bukkit.getCurrentTick());
    }

    private void refreshAllGlows() {
        int now = Bukkit.getCurrentTick();
        for (Map.Entry<UUID, GlowedEntity> entry : new ArrayList<>(glowedEntities.entrySet())) {
            syncTeam(entry.getKey(), entry.getValue(), now);
        }
    }

    /** Drops claims that ran out, then keeps the entity in the team of the strongest one left, or puts it back in its own team. */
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
            glowTeam.addEntry(entry); // also moves it out of any other team, such as a rank team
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

    /** The connection to TAB, made the first time a player glows (TAB loads after this plugin), or null without TAB. */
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

    /** Ended early (death, quit, cleared): take our Glowing off, but never somebody else's longer one. */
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

    /** The scoreboard entry of an entity: a player's name, anything else's UUID. */
    private static String scoreboardEntryOf(LivingEntity entity) {
        return entity instanceof Player player ? player.getName() : entity.getUniqueId().toString();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stopAllGlows(event.getPlayer().getUniqueId()); // team entries are saved by name, so never leave one behind
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        stopAllGlows(event.getEntity().getUniqueId());
    }

    private void shutdown() {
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
