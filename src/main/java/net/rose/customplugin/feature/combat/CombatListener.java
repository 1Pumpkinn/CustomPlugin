package net.rose.customplugin.feature.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The combat system ({@code combat} in config.yml). A player who hits another player, or is hit by one, is in combat
 * for {@code combat.duration-seconds} (30 by default), and while they are, they can't run commands. Ability damage
 * counts like a hit, so this works for every weapon: abilities deal their damage through the normal damage event
 * with the caster as the source. Hitting mobs does not put anyone in combat. Dying ends it.
 *
 * <p>Leaving in combat (quitting or timing out) is combat logging: the player dies, everything they carry drops on
 * the floor. A server stop or restart is not punished: nobody is killed, combat is just cleared. Being kicked isn't punished either.
 *
 * <p>Players with {@link #BYPASS_PERMISSION} are never put in combat and can always run commands.
 */
public final class CombatListener implements Listener {

    public static final String BYPASS_PERMISSION = "customplugin.combat.bypass";

    private static final long CHECK_INTERVAL_TICKS = 20L;

    /** The running combat system, for hits that deal no damage and so never reach {@link #onDamage}. */
    private static CombatListener active;

    private final JavaPlugin plugin;
    /** Player -> when their combat ends (System.currentTimeMillis). */
    private final Map<UUID, Long> combatEnds = new HashMap<>();
    /** Player -> the latest player who hit them. When that player dies, this player's combat ends. */
    private final Map<UUID, UUID> lastAttacker = new HashMap<>();
    /** Player -> the latest player they hit. Used only while nobody has hit them (see {@link #onDeath}). */
    private final Map<UUID, UUID> lastTarget = new HashMap<>();
    private final BukkitTask task;
    /** Set when the plugin is shutting down, so the players removed at that point aren't treated as combat loggers. */
    private volatile boolean stopping;

    public CombatListener(JavaPlugin plugin) {
        this.plugin = plugin;
        active = this;
        // Always scheduled: enabled / duration are read from the config each time, so /customplugin reload applies them.
        this.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick,
                CHECK_INTERVAL_TICKS, CHECK_INTERVAL_TICKS);
    }

    public void shutdown() {
        stopping = true;
        active = null;
        task.cancel();
        combatEnds.clear();
        lastAttacker.clear();
        lastTarget.clear();
    }

    private boolean isEnabled() {
        return plugin.getConfig().getBoolean("combat.enabled", true);
    }

    private long durationMillis() {
        return Math.max(1, plugin.getConfig().getInt("combat.duration-seconds", 30)) * 1000L;
    }

    /** Whether the player is in combat right now. */
    public boolean isInCombat(Player player) {
        return secondsLeft(player) > 0;
    }

    /** Whole seconds of combat the player has left, 0 if they are not in combat. */
    public int secondsLeft(Player player) {
        if (!isEnabled()) return 0;
        Long ends = combatEnds.get(player.getUniqueId());
        if (ends == null) return 0;
        long left = ends - System.currentTimeMillis();
        return left <= 0 ? 0 : (int) Math.ceil(left / 1000.0);
    }

    /** Puts the player in combat (or restarts the timer). */
    public void tag(Player player) {
        if (!isEnabled() || player.hasPermission(BYPASS_PERMISSION)) return;
        // A player who just died (killed by a reflected hit, say, before this hit's own tagging ran) stays out of combat.
        if (player.isDead() || player.getHealth() <= 0) return;
        GameMode mode = player.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) return;

        boolean wasInCombat = isInCombat(player);
        combatEnds.put(player.getUniqueId(), System.currentTimeMillis() + durationMillis());
        if (!wasInCombat) {
            player.sendMessage(Component.text("You are in combat for " + (durationMillis() / 1000)
                    + " seconds. You can't use commands.", NamedTextColor.RED));
        }
    }

    /** Once a second: shows each player in combat their time left, and ends combat that has run out. */
    private void tick() {
        long now = System.currentTimeMillis();
        boolean actionBar = isEnabled() && plugin.getConfig().getBoolean("combat.action-bar", true);
        combatEnds.entrySet().removeIf(entry -> {
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (entry.getValue() > now) {
                if (actionBar && player != null) {
                    int left = (int) Math.ceil((entry.getValue() - now) / 1000.0);
                    player.sendActionBar(Component.text("In combat: ", NamedTextColor.RED)
                            .append(Component.text(left + "s", NamedTextColor.WHITE)));
                }
                return false;
            }
            if (player != null) announceEnd(player);
            lastAttacker.remove(entry.getKey());
            lastTarget.remove(entry.getKey());
            return true;
        });
    }

    private void announceEnd(Player player) {
        if (!isEnabled()) return;
        if (plugin.getConfig().getBoolean("combat.action-bar", true)) {
            player.sendActionBar(Component.text("You are no longer in combat", NamedTextColor.GREEN));
        }
        player.sendMessage(Component.text("You are no longer in combat.", NamedTextColor.GREEN));
    }

    /** Ends the player's combat right away. */
    private void end(Player player) {
        if (combatEnds.remove(player.getUniqueId()) != null) announceEnd(player);
    }

    /**
     * MONITOR, so only hits that really landed count (a hit another plugin or the weapon limit cancelled does not).
     * The source is the entity that caused the damage, so arrows and ability damage count for whoever shot or cast them.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = attackerOf(event);
        if (attacker != null) engage(attacker, victim);
    }

    /** Counts as a hit for combat even though no damage was dealt, for abilities that only apply effects. */
    public static void hit(Player attacker, Player victim) {
        if (active != null) active.engage(attacker, victim);
    }

    private void engage(Player attacker, Player victim) {
        if (attacker.equals(victim)) return;
        // The attacker already died (the Uno Reverse Shield's reflect can kill them before this runs): that fight is over.
        if (attacker.isDead()) return;

        tag(victim);
        tag(attacker);
        lastAttacker.put(victim.getUniqueId(), attacker.getUniqueId());
        lastTarget.put(attacker.getUniqueId(), victim.getUniqueId());
    }

    private static Player attackerOf(EntityDamageByEntityEvent event) {
        Entity cause = event.getDamageSource().getCausingEntity();
        if (cause instanceof Player player) return player;
        Entity damager = event.getDamager();
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    /**
     * Dying ends the victim's own combat, and ends the combat of everyone the victim was the latest opponent of:
     * a player is out of combat when the latest player who hit them dies, even if others hit them earlier and are
     * still alive. A player nobody has hit (they only attacked) is freed when the last player they hit dies.
     */
    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        UUID dead = event.getEntity().getUniqueId();

        combatEnds.remove(dead);
        lastAttacker.remove(dead);
        lastTarget.remove(dead);

        for (UUID id : new ArrayList<>(combatEnds.keySet())) {
            UUID hitMeLast = lastAttacker.get(id);
            boolean freed = hitMeLast != null ? hitMeLast.equals(dead) : dead.equals(lastTarget.get(id));
            if (!freed) continue;

            Player player = plugin.getServer().getPlayer(id);
            if (player != null) end(player);
            else combatEnds.remove(id);
            lastAttacker.remove(id);
            lastTarget.remove(id);
        }
    }

    /** Whatever tagged the player around the moment they died, they come back out of combat. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        combatEnds.remove(id);
        lastAttacker.remove(id);
        lastTarget.remove(id);
    }

    /** Combat logging: leaving in combat kills the player and drops all their items (no ban). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        boolean wasInCombat = isInCombat(player);

        // Combat never outlives the session, whatever happens below.
        combatEnds.remove(player.getUniqueId());

        if (!wasInCombat || player.hasPermission(BYPASS_PERMISSION)) return;
        if (plugin.getServer().isStopping() || stopping) return; // restart / stop: nobody is punished

        PlayerQuitEvent.QuitReason reason = event.getReason();
        if (reason != PlayerQuitEvent.QuitReason.DISCONNECTED && reason != PlayerQuitEvent.QuitReason.TIMED_OUT) {
            return; // kicked (by an admin, or by the server closing) is not combat logging
        }

        // Everything on the floor, whatever the keepInventory gamerule says.
        Location where = player.getLocation();
        PlayerInventory inventory = player.getInventory();
        for (ItemStack stack : inventory.getContents()) {
            if (stack == null || stack.getType().isAir()) continue;
            where.getWorld().dropItemNaturally(where, stack);
        }
        inventory.clear();

        player.setHealth(0.0);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        int left = secondsLeft(player);
        if (left <= 0 || player.hasPermission(BYPASS_PERMISSION)) return;
        if (isAllowed(event.getMessage())) return;

        event.setCancelled(true);
        player.sendMessage(Component.text("You can't use commands while in combat (" + left + "s left).",
                NamedTextColor.RED));
    }

    /** Whether the command (as typed, with its slash) is in {@code combat.allowed-commands}. */
    private boolean isAllowed(String message) {
        List<String> allowed = plugin.getConfig().getStringList("combat.allowed-commands");
        if (allowed.isEmpty()) return false;

        String label = message.startsWith("/") ? message.substring(1) : message;
        int space = label.indexOf(' ');
        if (space >= 0) label = label.substring(0, space);
        label = label.toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':'); // /minecraft:msg counts as msg
        if (colon >= 0) label = label.substring(colon + 1);

        for (String command : allowed) {
            if (command.replaceFirst("^/", "").toLowerCase(Locale.ROOT).equals(label)) return true;
        }
        return false;
    }
}
