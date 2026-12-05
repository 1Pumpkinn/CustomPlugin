package net.rose.customPlugin.weapon.santahat;

import net.kyori.adventure.text.format.NamedTextColor;
import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.limit.WeaponLimit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Santa Hat: while it is worn (and not disabled by the weapon limit), every player and every mannequin that is
 * crouching within {@link SantaHat#RADIUS} blocks of the wearer glows red, outline and all, through walls, for as long
 * as they crouch.
 *
 * <p>Glowing is the vanilla effect, and its color is the color of the entity's scoreboard team (a player's entry is
 * their name, anything else's its UUID), so a crouching one is moved to a red team for as long as it glows and put
 * back in its own team (if it had one) afterwards. The
 * effect is refreshed every few ticks for a short time, so it can never be left on someone. A longer Glowing that
 * comes from somewhere else (the Hunter's Bow) is never cut short or removed.
 */
public final class SantaHatListener implements Listener {

    private static final String TEAM_NAME = "cp_santa_red";
    private static final int SCAN_TICKS = 5;
    /** Just over two scans, so the glow ends right after the player stops crouching even if the scan stops. */
    private static final int GLOW_TICKS = SCAN_TICKS * 2 + 2;
    private static final int HELMET_SLOT = 39;

    private final JavaPlugin plugin;
    private final SantaHat hat;
    private final WeaponLimit limit;
    private final Scoreboard scoreboard;
    private final Team redTeam;
    private final BukkitTask scan;
    /** Every player and mannequin currently glowing because of a hat, with the team they were in before. */
    private final Map<UUID, Lit> lit = new HashMap<>();

    private record Lit(String entry, String previousTeam) {
    }

    public SantaHatListener(JavaPlugin plugin, SantaHat hat, WeaponLimit limit) {
        this.plugin = plugin;
        this.hat = hat;
        this.limit = limit;
        this.scoreboard = plugin.getServer().getScoreboardManager().getMainScoreboard();

        // A red team left over from a crash is thrown away; its members are in no team again.
        Team old = scoreboard.getTeam(TEAM_NAME);
        if (old != null) old.unregister();
        this.redTeam = scoreboard.registerNewTeam(TEAM_NAME);
        this.redTeam.color(NamedTextColor.RED);

        this.scan = plugin.getServer().getScheduler().runTaskTimer(plugin, this::scan, SCAN_TICKS, SCAN_TICKS);
    }

    /** Stops the scan, takes the glow off everyone and removes the red team. */
    public void shutdown() {
        scan.cancel();
        for (UUID id : new ArrayList<>(lit.keySet())) unlight(id);
        try {
            redTeam.unregister();
        } catch (IllegalStateException ignored) {
            // already gone
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        unlight(event.getPlayer().getUniqueId()); // team entries are saved by name, so never leave one behind
    }

    private boolean active(Player wearer) {
        return !wearer.isDead() && hat.isWorn(wearer) && !limit.disabledSlots(wearer).containsKey(HELMET_SLOT);
    }

    private void scan() {
        Map<UUID, LivingEntity> crouching = new HashMap<>();
        double radiusSquared = (double) SantaHat.RADIUS * SantaHat.RADIUS;
        for (Player wearer : plugin.getServer().getOnlinePlayers()) {
            if (!active(wearer)) continue;
            for (Player other : wearer.getWorld().getNearbyPlayers(wearer.getLocation(), SantaHat.RADIUS)) {
                if (!other.isSneaking() || !Targets.isValidPlayer(wearer, other)) continue;
                if (other.getLocation().distanceSquared(wearer.getLocation()) > radiusSquared) continue;
                crouching.put(other.getUniqueId(), other);
            }
            // A mannequin crouches by being posed that way (it has no sneak key).
            for (Mannequin mannequin : wearer.getWorld().getNearbyEntitiesByType(Mannequin.class, wearer.getLocation(), SantaHat.RADIUS)) {
                if (mannequin.getPose() != Pose.SNEAKING || !Targets.isValidTarget(wearer, mannequin)) continue;
                if (mannequin.getLocation().distanceSquared(wearer.getLocation()) > radiusSquared) continue;
                crouching.put(mannequin.getUniqueId(), mannequin);
            }
        }

        for (UUID id : new ArrayList<>(lit.keySet())) {
            if (!crouching.containsKey(id)) unlight(id);
        }
        for (LivingEntity entity : crouching.values()) light(entity);
    }

    /** The scoreboard entry of an entity: a player's name, anything else's UUID. */
    private static String entryOf(LivingEntity entity) {
        return entity instanceof Player player ? player.getName() : entity.getUniqueId().toString();
    }

    private void light(LivingEntity target) {
        PotionEffect current = target.getPotionEffect(PotionEffectType.GLOWING);
        boolean foreign = current != null && current.getDuration() > GLOW_TICKS; // someone else's longer glow
        if (!foreign) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, GLOW_TICKS, 0, false, false, false));
        }
        if (lit.containsKey(target.getUniqueId())) return;

        String entry = entryOf(target);
        Team previous = scoreboard.getEntryTeam(entry);
        String previousName = previous == null || previous.equals(redTeam) ? null : previous.getName();
        lit.put(target.getUniqueId(), new Lit(entry, previousName));
        redTeam.addEntry(entry);
    }

    private void unlight(UUID id) {
        Lit state = lit.remove(id);
        if (state == null) return;

        redTeam.removeEntry(state.entry());
        if (state.previousTeam() != null) {
            Team previous = scoreboard.getTeam(state.previousTeam());
            if (previous != null) previous.addEntry(state.entry());
        }
        if (!(plugin.getServer().getEntity(id) instanceof LivingEntity target)) return; // offline or unloaded
        PotionEffect current = target.getPotionEffect(PotionEffectType.GLOWING);
        if (current != null && current.getDuration() <= GLOW_TICKS) { // ours, not a longer one from elsewhere
            target.removePotionEffect(PotionEffectType.GLOWING);
        }
    }
}
