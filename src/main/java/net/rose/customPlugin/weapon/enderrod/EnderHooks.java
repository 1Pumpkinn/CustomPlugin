package net.rose.customPlugin.weapon.enderrod;

import net.rose.customPlugin.api.target.Targets;
import net.rose.customPlugin.combat.CombatTeleportGuard;
import net.rose.customPlugin.spawn.AbilityZone;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * The Ender Rod's hook: a real vanilla fishing hook, so the client draws the line and switches the rod to its "cast"
 * texture by itself (see items/ender_rod.json). It is tagged in its persistent data, never kept in a map, and a task
 * removes it after at most {@link #MAX_FLIGHT_TICKS} ticks, so nothing is left behind.
 */
public final class EnderHooks {

    private static final double SPEED = 1.6;
    private static final int MAX_FLIGHT_TICKS = 60;

    private final JavaPlugin plugin;
    private final NamespacedKey hookTag;

    public EnderHooks(JavaPlugin plugin) {
        this.plugin = plugin;
        this.hookTag = new NamespacedKey(plugin, "ender_hook_projectile");
    }

    public boolean isHook(Projectile projectile) {
        return projectile instanceof FishHook
                && projectile.getPersistentDataContainer().has(hookTag, PersistentDataType.BYTE);
    }

    /** The player's live hook (ours from F, or a normal right-click cast), or null. */
    public FishHook activeHook(Player player) {
        FishHook hook = player.getFishHook();
        return hook != null && hook.isValid() ? hook : null;
    }

    /** Throws the hook from the player's eyes. */
    public void cast(Player player) {
        FishHook hook = player.launchProjectile(FishHook.class, player.getEyeLocation().getDirection().multiply(SPEED));
        hook.setPersistent(false);
        hook.getPersistentDataContainer().set(hookTag, PersistentDataType.BYTE, (byte) 1);

        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_FISHING_BOBBER_THROW, SoundCategory.PLAYERS, 1.0f, 1.0f);

        new BukkitRunnable() {
            private int ticks;

            @Override
            public void run() {
                if (!hook.isValid() || !player.isOnline() || ++ticks > MAX_FLIGHT_TICKS) {
                    hook.remove();
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Pulls the hook back in without doing anything. */
    public void reel(Player player, FishHook hook) {
        hook.remove();
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, SoundCategory.PLAYERS, 1.0f, 1.0f);
    }

    /** The hook hit a player or mob: the two trade places and keep looking the way they were. */
    public void swap(Player player, LivingEntity victim) {
        if (!player.isOnline() || player.isDead() || !Targets.isValidTarget(player, victim)) return;
        if (AbilityZone.contains(victim.getLocation())) return;

        Location mine = player.getLocation();
        Location theirs = victim.getLocation();
        Location toPlayer = theirs.clone();
        toPlayer.setYaw(mine.getYaw());
        toPlayer.setPitch(mine.getPitch());
        Location toVictim = mine.clone();
        toVictim.setYaw(theirs.getYaw());
        toVictim.setPitch(theirs.getPitch());

        effects(mine);
        effects(theirs);
        // The swap is the rod's ability, so it works in combat (the combat teleport guard lets it through).
        CombatTeleportGuard.allow(() -> {
            player.teleport(toPlayer);
            victim.teleport(toVictim);
        });
        player.setFallDistance(0f);
        victim.setFallDistance(0f);
    }

    private static void effects(Location at) {
        World world = at.getWorld();
        world.playSound(at.clone().add(0, 1.0, 0), Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.9f, 1.2f);
    }
}
