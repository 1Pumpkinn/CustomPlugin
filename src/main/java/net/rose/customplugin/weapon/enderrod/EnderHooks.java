package net.rose.customplugin.weapon.enderrod;

import net.rose.customplugin.api.target.Targets;
import net.rose.customplugin.feature.combat.CombatTeleportGuard;
import net.rose.customplugin.feature.spawn.AbilityZone;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** The Ender Rod's swap: the player and whatever their primed bobber hit or is hooked onto trade places. */
public final class EnderHooks {

    /**
     * The two trade places and keep looking the way they were.
     *
     * @return whether the swap happened (false if either side is not a valid target or is in the spawn zone)
     */
    public boolean swap(Player player, LivingEntity victim) {
        if (!player.isOnline() || player.isDead() || !Targets.canTarget(player, victim)) return false;
        if (AbilityZone.contains(victim.getLocation())) return false;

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
        return true;
    }

    private static void effects(Location at) {
        World world = at.getWorld();
        world.playSound(at.clone().add(0, 1.0, 0), Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 0.9f, 1.2f);
    }
}
