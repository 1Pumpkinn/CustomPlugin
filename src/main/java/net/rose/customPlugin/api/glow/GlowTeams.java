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
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * The one place that makes entities glow in a color. A glow takes its color from the entity's scoreboard team, and an
 * entity can only be in one team, so every weapon that glows (Santa Hat red, Sift Spear aqua, Hunter's Bow yellow)
 * goes through here instead of keeping a team of its own. Each weapon makes a <em>claim</em> (color, priority,
 * duration); the claim with the highest priority that is still running decides the color, and when none are left the
 * entity goes back to the team it was in before.
 */
public final class GlowTeams implements Listener {

    /** Lowest to highest: when two weapons light the same entity, the higher one's color shows. */
    public static final int PRIORITY_SANTA = 0;
    public static final int PRIORITY_HUNTER = 1;
    public static final int PRIORITY_SIFT = 2;

    private static final String TEAM_PREFIX = "cp_glow_";
    private static final int SCAN_TICKS = 5;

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

    private record Claim(NamedTextColor color, int expiresAtTick) {
    }

    private static final class State {
        private final String entry;
        private final String previousTeam;
        private final Map<Integer, Claim> claims = new HashMap<>();
        /** When the Glowing effect this class last applied ends. */
        private int effectUntilTick;

        private State(String entry, String previousTeam) {
            this.entry = entry;
            this.previousTeam = previousTeam;
        }
    }

    private final JavaPlugin plugin;
    private final Scoreboard scoreboard;
    private final BukkitTask scan;
    private final Map<NamedTextColor, Team> teams = new HashMap<>();
    private final Map<UUID, State> states = new HashMap<>();

    private GlowTeams(JavaPlugin plugin) {
        this.plugin = plugin;
        this.scoreboard = plugin.getServer().getScoreboardManager().getMainScoreboard();
        // Teams left over from a crash are thrown away; their members are in no team again.
        for (Team team : new ArrayList<>(scoreboard.getTeams())) {
            if (team.getName().startsWith(TEAM_PREFIX)) team.unregister();
        }
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.scan = plugin.getServer().getScheduler().runTaskTimer(plugin, this::scan, SCAN_TICKS, SCAN_TICKS);
    }

    /**
     * Makes the target glow in {@code color} for {@code ticks}. A longer Glowing that is already on the target (from
     * anywhere) is never cut short. Calling it again refreshes the claim.
     */
    public void glow(LivingEntity target, NamedTextColor color, int priority, int ticks) {
        int now = Bukkit.getCurrentTick();
        State state = states.computeIfAbsent(target.getUniqueId(), id -> {
            String entry = entryOf(target);
            Team previous = scoreboard.getEntryTeam(entry);
            return new State(entry, previous == null || isOurs(previous) ? null : previous.getName());
        });
        state.claims.put(priority, new Claim(color, now + ticks));

        PotionEffect current = target.getPotionEffect(PotionEffectType.GLOWING);
        boolean longer = current != null && (current.isInfinite() || current.getDuration() >= ticks);
        if (!longer) {
            // Particles off, icon on: a lit-up player can see why.
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, false, false, true));
            state.effectUntilTick = now + ticks;
        }
        update(target.getUniqueId(), state, now);
    }

    /** Ends one weapon's claim on the entity now (the Glowing effect is taken off too if it was ours and nobody else wants it). */
    public void clear(UUID id, int priority) {
        State state = states.get(id);
        if (state == null) return;
        state.claims.remove(priority);
        update(id, state, Bukkit.getCurrentTick());
    }

    /** Ends every claim on the entity now (it died or left). */
    public void release(UUID id) {
        State state = states.get(id);
        if (state == null) return;
        state.claims.clear();
        update(id, state, Bukkit.getCurrentTick());
    }

    // ------------------------------------------------------------------ Internals

    private void scan() {
        int now = Bukkit.getCurrentTick();
        for (Map.Entry<UUID, State> entry : new ArrayList<>(states.entrySet())) {
            update(entry.getKey(), entry.getValue(), now);
        }
    }

    /** Drops claims that ran out, then puts the entity in the team of the strongest one left, or back in its own team. */
    private void update(UUID id, State state, int now) {
        Iterator<Claim> it = state.claims.values().iterator();
        while (it.hasNext()) {
            if (it.next().expiresAtTick() <= now) it.remove();
        }

        if (state.claims.isEmpty()) {
            states.remove(id);
            Team current = scoreboard.getEntryTeam(state.entry);
            if (current != null && isOurs(current)) {
                current.removeEntry(state.entry);
                if (state.previousTeam != null) {
                    Team previous = scoreboard.getTeam(state.previousTeam);
                    if (previous != null) previous.addEntry(state.entry);
                }
            }
            // Ended early (death, quit, cleared): take our Glowing off, but never somebody else's longer one.
            if (plugin.getServer().getEntity(id) instanceof LivingEntity entity) {
                PotionEffect effect = entity.getPotionEffect(PotionEffectType.GLOWING);
                if (effect != null && !effect.isInfinite() && effect.getDuration() <= state.effectUntilTick - now + 2) {
                    entity.removePotionEffect(PotionEffectType.GLOWING);
                }
            }
            return;
        }

        int best = Integer.MIN_VALUE;
        for (int priority : state.claims.keySet()) best = Math.max(best, priority);
        Team team = teamFor(state.claims.get(best).color());
        if (!team.equals(scoreboard.getEntryTeam(state.entry))) team.addEntry(state.entry); // moves it out of any other team
    }

    private Team teamFor(NamedTextColor color) {
        return teams.computeIfAbsent(color, c -> {
            Team team = scoreboard.registerNewTeam(TEAM_PREFIX + NamedTextColor.NAMES.key(c));
            team.color(c);
            return team;
        });
    }

    private static boolean isOurs(Team team) {
        return team.getName().startsWith(TEAM_PREFIX);
    }

    /** The scoreboard entry of an entity: a player's name, anything else's UUID. */
    private static String entryOf(LivingEntity entity) {
        return entity instanceof Player player ? player.getName() : entity.getUniqueId().toString();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        release(event.getPlayer().getUniqueId()); // team entries are saved by name, so never leave one behind
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        release(event.getEntity().getUniqueId());
    }

    private void shutdown() {
        scan.cancel();
        for (UUID id : new ArrayList<>(states.keySet())) release(id);
        for (Team team : teams.values()) {
            try {
                team.unregister();
            } catch (IllegalStateException ignored) {
                // already gone
            }
        }
        teams.clear();
    }
}
